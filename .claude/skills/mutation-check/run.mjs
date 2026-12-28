// 임시 worktree에서 구현을 망가뜨리고, 어느 테스트가 잡았는지 보여준다.
// 사용법: node .claude/skills/mutation-check/run.mjs <목록.json>
import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const WINDOWS = process.platform === 'win32';
const RESULTS = 'build/test-results/test';

function git(args, cwd = process.cwd()) {
  const result = spawnSync('git', args, { cwd, encoding: 'utf8' });
  if (result.status !== 0) throw new Error(`git ${args.join(' ')} 실패\n${result.stderr}`);
  return result.stdout.trim();
}

function breakCode(dir, { name, file, find, replace }) {
  const path = join(dir, file);
  const source = readFileSync(path, 'utf8').replace(/\r\n/g, '\n');
  const count = source.split(find).length - 1;
  if (count !== 1) throw new Error(`"${name}": find가 ${file}에 ${count}번 나옵니다. 한 번이어야 합니다.`);
  writeFileSync(path, source.replace(find, () => replace));
}

function runTests(dir, tests) {
  rmSync(join(dir, RESULTS), { recursive: true, force: true });
  const args = ['test', '-x', 'jacocoTestReport', '--console=plain', ...tests.flatMap((t) => ['--tests', `"${t}"`])];
  // Windows의 .bat은 셸을 거쳐야 실행된다
  const result = spawnSync([WINDOWS ? '.\\gradlew.bat' : './gradlew', ...args].join(' '),
    { cwd: dir, shell: true, encoding: 'utf8', maxBuffer: 1 << 28 });
  return { output: result.stdout + result.stderr, ...readResults(join(dir, RESULTS)) };
}

function readResults(dir) {
  const decode = (s) => s.replace(/&#(\d+);/g, (_, n) => String.fromCharCode(n))
    .replace(/&quot;/g, '"').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&apos;/g, "'").replace(/&amp;/g, '&');
  let total = 0;
  const failed = [];
  for (const file of existsSync(dir) ? readdirSync(dir).filter((f) => f.endsWith('.xml')) : []) {
    const xml = readFileSync(join(dir, file), 'utf8');
    for (const [, attributes, next] of xml.matchAll(/<testcase ([^>]*?)\/?>\s*(<failure|<error)?/g)) {
      total++;
      if (!next) continue;
      const value = (key) => decode(attributes.match(new RegExp(`(?:^|\\s)${key}="([^"]*)"`))?.[1] ?? '');
      failed.push(`${value('classname').split('.').pop()} | ${value('name')}`);
    }
  }
  return { total, failed };
}

const { tests, groups } = JSON.parse(readFileSync(process.argv[2], 'utf8'));
for (const mutation of groups.flat()) {
  for (const key of ['name', 'file', 'find', 'expect']) {
    if (!mutation[key]) throw new Error(`${key}가 없습니다: ${JSON.stringify(mutation)}`);
  }
}
if (git(['status', '--porcelain'])) throw new Error('커밋 안 된 변경이 있습니다. 먼저 커밋하세요.');

const root = git(['rev-parse', '--show-toplevel']);
const temp = mkdtempSync(join(tmpdir(), 'mutation-check-'));
const dir = join(temp, 'w');
let missed = 0;

try {
  git(['worktree', 'add', '--detach', dir, 'HEAD'], root);

  for (const [index, group] of groups.entries()) {
    group.forEach((mutation) => breakCode(dir, mutation));
    const { output, total, failed } = runTests(dir, tests);
    git(['checkout', '--', '.'], dir);

    console.log(`\n== 묶음 ${index + 1}: 테스트 ${total}개 중 ${failed.length}개 실패`);
    // 컴파일 오류나 Docker 문제는 테스트가 잡은 것이 아니다
    if (total === 0) throw new Error(`테스트가 하나도 돌지 않았습니다.\n${output.slice(-3000)}`);

    for (const { name, expect } of group) {
      const caught = failed.filter((test) => test.includes(expect));
      if (caught.length === 0) missed++;
      console.log(`${caught.length ? '잡음   ' : '못 잡음'} | ${name} | ${caught[0] ?? `기대한 테스트: ${expect}`}`);
    }
    const unexpected = failed.filter((test) => !group.some(({ expect }) => test.includes(expect)));
    if (unexpected.length) console.log(`그 밖에 실패한 테스트:\n  ${unexpected.join('\n  ')}`);
  }
} finally {
  // git worktree remove는 Windows에서 경로가 길면 실패한다
  rmSync(temp, { recursive: true, force: true, maxRetries: 5, retryDelay: 500 });
  git(['worktree', 'prune'], root);
}

console.log(missed ? `\n못 잡은 것이 ${missed}개 있습니다.` : '\n모두 잡았습니다.');
process.exitCode = missed ? 1 : 0;
