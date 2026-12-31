package org.example.stockradar.feature.auth.repository;

import org.example.stockradar.feature.auth.entity.WithdrawnAccount;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;

public interface WithdrawnAccountRepository extends Repository<WithdrawnAccount, String> {

    /** 기한이 지났지만 아직 지우지 않은 줄이 있으면 덮어쓴다 */
    @Modifying
    @Query(value = "INSERT INTO withdrawn_account (key_hash, blocked_until) VALUES (:hash, :until) " +
            "ON DUPLICATE KEY UPDATE blocked_until = :until", nativeQuery = true)
    void block(@Param("hash") String hash, @Param("until") LocalDate until);

    /** 가장 늦게 풀리는 날. 막힌 것이 없으면 null */
    @Query("SELECT MAX(w.blockedUntil) FROM WithdrawnAccount w WHERE w.keyHash IN :hashes AND w.blockedUntil > :today")
    LocalDate findBlockedUntil(@Param("hashes") Collection<String> hashes, @Param("today") LocalDate today);

    @Modifying
    @Query("DELETE FROM WithdrawnAccount w WHERE w.blockedUntil <= :today")
    int deleteExpired(@Param("today") LocalDate today);
}
