package com.modeltech.datamasteryhub.modules.course.entity;

import com.modeltech.datamasteryhub.common.persistence.BaseEntity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Fichier d'un dépôt. Clé de stockage aléatoire, privée : jamais d'adresse publique. */
@Entity
@Table(name = "assignment_files")
@Getter @Setter @NoArgsConstructor
public class AssignmentFile extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "deposit_id", nullable = false, updatable = false)
    private AssignmentDeposit deposit;

    @Column(nullable = false)
    private String name;

    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(name = "object_key", nullable = false, length = 512)
    private String objectKey;
}
