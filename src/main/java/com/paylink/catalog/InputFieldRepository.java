package com.paylink.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface InputFieldRepository extends JpaRepository<InputField, UUID> {
    List<InputField> findByServiceId(UUID serviceId);
}
