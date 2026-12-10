package com.edmara.alimentos.raffle.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateRaffleRequest(
    @NotBlank(message = "Nome do sorteio é obrigatório")
    @Size(max = 150, message = "Nome do sorteio pode ter no máximo 150 caracteres")
    String name,
    @NotNull(message = "Data inicial é obrigatória") LocalDate startDate,
    @NotNull(message = "Data final é obrigatória") LocalDate endDate,
    @NotNull(message = "Valor do cupom é obrigatório")
    @DecimalMin(value = "0.01", message = "Valor do cupom deve ser maior que zero")
    BigDecimal couponValue
) {
}
