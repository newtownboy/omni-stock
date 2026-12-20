-- 실행할 때마다 처음 상태로 되돌린다. 앱을 한 번 띄워 Flyway가 테이블을 만든 뒤에 실행한다.
delete from order_line;
delete from orders;
delete from stock;

-- 상품 1: 인기 상품. 측정 중에 재고가 바닥나지 않게 넉넉히 둔다
-- 수량을 바꾸면 check.sql의 100000도 같이 바꾼다
insert into stock (product_id, quantity) values (1, 100000);

-- 상품 2~101: 일반 상품 100개. 조회 시나리오에서만 쓴다
insert into stock (product_id, quantity)
with recursive seq (n) as (
    select 2
    union all
    select n + 1 from seq where n < 101
)
select n, 1000 from seq;

select count(*) as stock_rows, sum(product_id = 1) as hot_rows from stock;
