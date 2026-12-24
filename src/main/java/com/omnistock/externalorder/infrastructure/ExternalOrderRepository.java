package com.omnistock.externalorder.infrastructure;

import com.omnistock.externalorder.domain.ExternalOrder;
import com.omnistock.externalorder.domain.Mall;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExternalOrderRepository extends JpaRepository<ExternalOrder, Long> {

    @EntityGraph(attributePaths = "lines")
    Optional<ExternalOrder> findWithLinesById(Long id);

    @EntityGraph(attributePaths = "lines")
    Optional<ExternalOrder> findWithLinesByMallAndExternalOrderNo(Mall mall, String externalOrderNo);
}
