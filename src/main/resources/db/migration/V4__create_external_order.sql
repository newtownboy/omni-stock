-- 외부몰에서 받은 문자열은 글자가 하나라도 다르면 다른 값으로 본다
create table external_order (
    id                bigint      not null auto_increment,
    mall              varchar(20) not null,
    external_order_no varchar(50) character set utf8mb4 collate utf8mb4_0900_bin not null,
    status            varchar(20) not null,
    order_id          bigint      null,
    received_at       datetime(6) not null,
    primary key (id),
    constraint uk_external_order_no unique (mall, external_order_no)
);

create table external_order_line (
    external_order_id bigint       not null,
    line_no           int          not null,
    item_no           varchar(50)  character set utf8mb4 collate utf8mb4_0900_bin not null,
    option_name       varchar(200) character set utf8mb4 collate utf8mb4_0900_bin not null,
    item_name         varchar(200) character set utf8mb4 collate utf8mb4_0900_bin not null,
    quantity          int          not null,
    primary key (external_order_id, line_no),
    constraint fk_external_order_line_order foreign key (external_order_id) references external_order (id),
    constraint ck_external_order_line_quantity check (quantity between 1 and 10000)
);
