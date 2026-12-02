package com.modeltech.datamasteryhub.modules.training.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
@Schema(description = "Prolonger la date limite d'une échéance en attente")
public class ExtendDueDateRequest {

    @NotNull(message = "La nouvelle date limite est obligatoire")
    @Schema(description = "Nouvelle date limite (postérieure à l'actuelle, pas dans le passé)")
    private LocalDate dueDate;

    @NotBlank(message = "Le motif est obligatoire")
    @Size(max = 1000)
    private String reason;
}
