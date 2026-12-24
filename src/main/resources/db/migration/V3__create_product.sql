-- 검색에서 대소문자를 구분하지 않으려고 콜레이션을 적어 둔다
create table product (
    id     bigint       not null auto_increment,
    code   varchar(30)  character set utf8mb4 collate utf8mb4_0900_ai_ci not null,
    name   varchar(100) character set utf8mb4 collate utf8mb4_0900_ai_ci not null,
    status varchar(20)  not null,
    primary key (id),
    constraint uk_product_code unique (code)
);
