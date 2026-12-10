package com.edmara.alimentos.raffle;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RaffleDrawRepository extends JpaRepository<RaffleDraw, UUID> {

    @Query("SELECT d FROM RaffleDraw d WHERE d.raffle.id = :raffleId ORDER BY d.createdAt ASC")
    List<RaffleDraw> findByRaffleId(@Param("raffleId") UUID raffleId);

    @Query("SELECT COUNT(d) FROM RaffleDraw d WHERE d.raffle.id = :raffleId")
    long countByRaffleId(@Param("raffleId") UUID raffleId);
}
