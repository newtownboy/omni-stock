-- 정합성 확인: 남은 재고 + 판매 수량 = 초기 재고(100000)
-- 판매 수량은 취소되지 않은 주문의 상품 1 수량 합계
-- 100000은 seed.sql의 상품 1 재고와 같아야 한다
select s.quantity                                as remaining,
       coalesce(sold.qty, 0)                     as sold,
       s.quantity + coalesce(sold.qty, 0)        as total,
       s.quantity + coalesce(sold.qty, 0) = 100000 as consistent,
       (select count(*) from orders)             as orders
from stock s
left join (
    select ol.product_id, sum(ol.quantity) as qty
    from order_line ol
    join orders o on o.id = ol.order_id
    where o.status = 'CREATED'
    group by ol.product_id
) sold on sold.product_id = s.product_id
where s.product_id = 1;
