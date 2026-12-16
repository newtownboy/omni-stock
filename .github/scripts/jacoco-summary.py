"""JaCoCo XML 리포트를 읽어 마크다운 표로 출력한다. CI에서 job summary에 붙인다."""
import sys
import xml.etree.ElementTree as ET


def ratio(node, kind):
    for c in node.findall("counter"):
        if c.get("type") == kind:
            missed, covered = int(c.get("missed")), int(c.get("covered"))
            total = missed + covered
            pct = covered / total * 100 if total else 0.0
            return f"{pct:.1f}% ({covered}/{total})"
    return "-"


def main(path):
    root = ET.parse(path).getroot()
    print("## 커버리지 (JaCoCo)")
    print()
    print("| 범위 | 라인 | 브랜치 |")
    print("|---|---|---|")
    print(f"| **전체** | {ratio(root, 'LINE')} | {ratio(root, 'BRANCH')} |")
    for pkg in sorted(root.findall("package"), key=lambda p: p.get("name")):
        name = pkg.get("name").replace("/", ".")
        if ratio(pkg, "LINE") == "-":
            continue  # 인터페이스만 있는 패키지
        print(f"| {name} | {ratio(pkg, 'LINE')} | {ratio(pkg, 'BRANCH')} |")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "build/reports/jacoco/test/jacocoTestReport.xml")
