package com.paylink.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface BillerRepository extends JpaRepository<Biller, UUID> {
    Optional<Biller> findByCode(String code);
    List<Biller> findByActiveTrue();
}
