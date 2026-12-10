package com.edmara.alimentos.raffle;

import com.edmara.alimentos.raffle.dto.CreateRaffleRequest;
import com.edmara.alimentos.raffle.dto.RaffleDetailResponse;
import com.edmara.alimentos.raffle.dto.RaffleDrawResponse;
import com.edmara.alimentos.raffle.dto.RaffleSummaryResponse;
import com.edmara.alimentos.user.AppUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/raffles")
@PreAuthorize("hasRole('ADMIN')")
public class RaffleController {

    private final RaffleService raffleService;

    public RaffleController(RaffleService raffleService) {
        this.raffleService = raffleService;
    }

    @GetMapping
    public List<RaffleSummaryResponse> list() {
        return raffleService.list();
    }

    @PostMapping
    public ResponseEntity<RaffleSummaryResponse> create(
        @Valid @RequestBody CreateRaffleRequest request,
        @AuthenticationPrincipal AppUser currentUser
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(raffleService.create(request, currentUser));
    }

    @GetMapping("/{id}")
    public RaffleDetailResponse detail(@PathVariable UUID id) {
        return raffleService.detail(id);
    }

    @PostMapping("/{id}/draws")
    public ResponseEntity<RaffleDrawResponse> draw(@PathVariable UUID id, @AuthenticationPrincipal AppUser currentUser) {
        return ResponseEntity.status(HttpStatus.CREATED).body(raffleService.draw(id, currentUser));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        raffleService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
