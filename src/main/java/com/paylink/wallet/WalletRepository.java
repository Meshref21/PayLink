package com.paylink.wallet;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Access to wallets (ERD: wallets). */
public interface WalletRepository extends JpaRepository<Wallet, UUID> {

  /** The wallet of a user (ERD: users ||--|| wallets — exactly one). */
  Optional<Wallet> findByUser_Id(UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select w from Wallet w where w.id = :walletId")
  Optional<Wallet> findByIdForUpdate(@Param("walletId") UUID walletId);
}
