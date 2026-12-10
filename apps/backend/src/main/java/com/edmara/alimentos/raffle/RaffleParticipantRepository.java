package com.edmara.alimentos.raffle;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RaffleParticipantRepository extends JpaRepository<RaffleParticipant, UUID> {

    @Query("SELECT p FROM RaffleParticipant p WHERE p.raffle.id = :raffleId ORDER BY p.firstCoupon ASC")
    List<RaffleParticipant> findByRaffleId(@Param("raffleId") UUID raffleId);
}
