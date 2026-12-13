create table stock (
    product_id bigint not null,
    quantity   int    not null,
    primary key (product_id),
    constraint ck_stock_quantity check (quantity >= 0)
);

create table orders (
    id     bigint      not null auto_increment,
    status varchar(20) not null,
    primary key (id)
);

create table order_line (
    order_id   bigint not null,
    line_no    int    not null,
    product_id bigint not null,
    quantity   int    not null,
    primary key (order_id, line_no),
    constraint uk_order_line_product unique (order_id, product_id),
    constraint fk_order_line_order foreign key (order_id) references orders (id),
    constraint ck_order_line_quantity check (quantity >= 1)
);
