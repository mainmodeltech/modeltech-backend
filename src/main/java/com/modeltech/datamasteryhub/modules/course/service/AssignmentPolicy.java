package com.modeltech.datamasteryhub.modules.course.service;

import com.modeltech.datamasteryhub.modules.course.enums.AssignmentDueUnit;
import com.modeltech.datamasteryhub.modules.course.enums.AssignmentStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;

/**
 * Règles du dépôt d'un travail : échéance, retard, fichiers acceptés. Sans état et sans dépendance (testable seule) ;
 * le service ne fait que les appliquer.
 */
public final class AssignmentPolicy {

    /** Documents de travail courants ; jamais de page web ou de script exécutable par un navigateur (html, svg, js…). */
    public static final Set<String> ACCEPTED_EXTENSIONS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "xlsm", "csv", "txt", "md", "ppt", "pptx",
            "pbix", "pbit", "zip", "json", "sql", "py", "ipynb", "png", "jpg", "jpeg");
    public static final int MAX_FILES_PER_DEPOSIT = 10;
    public static final int MAX_FILE_MB = 25;
    public static final int MAX_NOTE_LENGTH = 2000;
    /** Durée de validité des liens de téléchargement. */
    public static final int DOWNLOAD_LINK_MINUTES = 15;

    private AssignmentPolicy() {
    }

    /** Échéance d'un travail ouvert à {@code startedAt} ; nulle si le travail n'a pas de délai. */
    public static LocalDateTime dueAt(LocalDateTime startedAt, Integer amount, AssignmentDueUnit unit) {
        if (amount == null || unit == null) return null;
        return startedAt.plus(unit.of(amount));
    }

    /** Un rendu est en retard s'il arrive après l'échéance (la seconde de l'échéance reste à l'heure). */
    public static boolean isLate(LocalDateTime dueAt, LocalDateTime submittedAt) {
        return dueAt != null && submittedAt.isAfter(dueAt);
    }

    /** Délai dépassé et rien encore rendu : seul l'état « ouvert » peut l'être. */
    public static boolean isOverdue(AssignmentStatus status, LocalDateTime dueAt, LocalDateTime now) {
        return status == AssignmentStatus.OPENED && dueAt != null && now.isAfter(dueAt);
    }

    /** Extension en minuscules, sans le point ; vide s'il n'y en a pas. */
    public static String extensionOf(String filename) {
        if (filename == null) return "";
        String name = filename.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** Nom affiché : sans chemin, sans caractères de contrôle, 255 caractères maximum. */
    public static String cleanName(String original) {
        String name = original == null ? "fichier" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) name = "fichier";
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    /** Remarque de l'apprenant : nulle si vide ; refusée au-delà de {@link #MAX_NOTE_LENGTH}. */
    public static String cleanNote(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String note = raw.strip();
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Remarque trop longue (" + MAX_NOTE_LENGTH + " caractères maximum).");
        }
        return note;
    }

    public static String sizeLabel(long bytes) {
        if (bytes < 1024 * 1024) return Math.max(1, Math.round(bytes / 1024.0)) + " Ko";
        return String.format(Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024.0));
    }
}
