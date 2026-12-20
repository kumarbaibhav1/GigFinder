package com.gigfinder.repository;

import com.gigfinder.model.User;
import com.gigfinder.model.WalletTransaction;
import com.gigfinder.model.enums.WalletTransactionStatus;
import com.gigfinder.model.enums.WalletTransactionType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    List<WalletTransaction> findTop100ByUserOrderByCreatedAtDescIdDesc(User user);

    List<WalletTransaction> findByTypeAndStatusOrderByCreatedAtAsc(WalletTransactionType type,
                                                                   WalletTransactionStatus status);

    List<WalletTransaction> findTop200ByTypeOrderByCreatedAtDesc(WalletTransactionType type);

    boolean existsByPaymentIdAndType(Long paymentId, WalletTransactionType type);

    /** Locks a payout request while an admin settles it, so it can't be paid and rejected at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM WalletTransaction t WHERE t.id = :id")
    Optional<WalletTransaction> findByIdForUpdate(@Param("id") Long id);
}
