package com.edmara.alimentos.raffle;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RaffleRepository extends JpaRepository<Raffle, UUID> {

    List<Raffle> findAllByOrderByStartDateDescCreatedAtDesc();

    // Trava a linha do sorteio pra dois cliques simultâneos em "Sortear" não congelarem
    // os cupons duas vezes nem sortearem o mesmo número.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Raffle r WHERE r.id = :id")
    Optional<Raffle> findByIdForUpdate(@Param("id") UUID id);
}
