package com.edmara.alimentos.whatsapp;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WhatsappBroadcastRepository extends JpaRepository<WhatsappBroadcast, UUID> {

    String SUMMARY_SELECT = """
        select new com.edmara.alimentos.whatsapp.BroadcastSummary(
            b.id,
            b.message,
            case when b.attachmentData is not null then true else false end,
            b.attachmentFileName,
            b.cityFilter,
            b.nameFilter,
            b.delaySeconds,
            b.status,
            count(r.id),
            coalesce(sum(case when r.status = com.edmara.alimentos.whatsapp.RecipientStatus.SENT then 1L else 0L end), 0L),
            coalesce(sum(case when r.status = com.edmara.alimentos.whatsapp.RecipientStatus.FAILED then 1L else 0L end), 0L),
            u.name,
            b.createdAt
        )
        from WhatsappBroadcast b
        join b.createdBy u
        left join b.recipients r
        """;

    String SUMMARY_GROUP_ORDER = """
        group by b.id, b.message, b.attachmentFileName, b.cityFilter, b.nameFilter,
            b.delaySeconds, b.status, u.name, b.createdAt
        order by b.createdAt desc
        """;

    @Query(SUMMARY_SELECT + SUMMARY_GROUP_ORDER)
    List<BroadcastSummary> findAllSummaries();

    @Query(SUMMARY_SELECT + " where u.id = :userId " + SUMMARY_GROUP_ORDER)
    List<BroadcastSummary> findSummariesByCreatedBy(@Param("userId") UUID userId);
}
