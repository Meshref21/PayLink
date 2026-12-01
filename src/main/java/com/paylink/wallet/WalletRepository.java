package com.paylink.wallet;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Access to wallets (ERD: wallets). */
public interface WalletRepository extends JpaRepository<Wallet, UUID> {

  /** The wallet of a user (ERD: users ||--|| wallets — exactly one). */
  Optional<Wallet> findByUser_Id(UUID userId);
}
