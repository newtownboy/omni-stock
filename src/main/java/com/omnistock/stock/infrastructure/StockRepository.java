package com.omnistock.stock.infrastructure;

import com.omnistock.stock.domain.Stock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface StockRepository extends JpaRepository<Stock, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stock s where s.productId in :productIds order by s.productId")
    List<Stock> findAllForUpdate(@Param("productIds") Collection<Long> productIds);

    /** 락 없이 읽는다. 읽은 순서대로 UPDATE가 나가므로 productId 순으로 읽는다. */
    @Query("select s from Stock s where s.productId in :productIds order by s.productId")
    List<Stock> findAllInOrder(@Param("productIds") Collection<Long> productIds);

    @Modifying
    @Query("""
            update Stock s set s.quantity = s.quantity - :quantity, s.version = s.version + 1
            where s.productId = :productId and s.quantity >= :quantity""")
    int decreaseIfEnough(@Param("productId") long productId, @Param("quantity") int quantity);

    @Modifying
    @Query("""
            update Stock s set s.quantity = s.quantity + :quantity, s.version = s.version + 1
            where s.productId = :productId""")
    int increase(@Param("productId") long productId, @Param("quantity") int quantity);

    /** 재고 0인 행을 넣는다. save는 이미 있는 행을 덮어쓸 수 있어서 INSERT로 보낸다. */
    @Modifying
    @Query(value = "insert into stock (product_id, quantity) values (:productId, 0)", nativeQuery = true)
    void insertEmpty(@Param("productId") long productId);

    @Query("select s.productId from Stock s where s.productId in :productIds")
    List<Long> findExistingProductIds(@Param("productIds") Collection<Long> productIds);
}
