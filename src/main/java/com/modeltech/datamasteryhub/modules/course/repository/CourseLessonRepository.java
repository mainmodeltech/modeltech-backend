package com.modeltech.datamasteryhub.modules.course.repository;

import com.modeltech.datamasteryhub.common.persistence.SoftDeleteRepository;
import com.modeltech.datamasteryhub.modules.course.entity.CourseLesson;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface CourseLessonRepository extends SoftDeleteRepository<CourseLesson, UUID> {

    /** Leçons non supprimées des formations données, dans l'ordre du programme. */
    @Query("""
            SELECT l FROM CourseLesson l
            JOIN FETCH l.module m
            JOIN FETCH m.bootcamp b
            WHERE b.id IN :bootcampIds AND l.isDeleted = false AND m.isDeleted = false
            ORDER BY b.id, m.position, l.position
            """)
    List<CourseLesson> findAllByBootcampIds(@Param("bootcampIds") Collection<UUID> bootcampIds);

    /**
     * Leçons qui comptent pour la <b>progression</b> de l'apprenant (déblocage séquentiel, pourcentage de leçons terminées,
     * suivi, certificat) : celles de {@link #findAllByBootcampIds} sauf les travaux à rendre, qui n'ont pas encore de
     * moyen d'être terminés (lot T1). Le lot T2 ne retiendra que les travaux obligatoires.
     */
    @Query("""
            SELECT l FROM CourseLesson l
            JOIN FETCH l.module m
            JOIN FETCH m.bootcamp b
            WHERE b.id IN :bootcampIds AND l.isDeleted = false AND m.isDeleted = false
              AND l.type <> com.modeltech.datamasteryhub.modules.course.enums.LessonType.ASSIGNMENT
            ORDER BY b.id, m.position, l.position
            """)
    List<CourseLesson> findAllTrackedByBootcampIds(@Param("bootcampIds") Collection<UUID> bootcampIds);

    /** Lives (non brouillon) qui commencent entre deux instants, avec leur formation. */
    @Query("""
            SELECT l FROM CourseLesson l
            JOIN FETCH l.module m
            JOIN FETCH m.bootcamp
            WHERE l.type = com.modeltech.datamasteryhub.modules.course.enums.LessonType.LIVE
              AND l.status <> com.modeltech.datamasteryhub.modules.course.enums.LessonStatus.DRAFT
              AND l.liveAt BETWEEN :from AND :to
              AND l.isDeleted = false AND m.isDeleted = false
            ORDER BY l.liveAt
            """)
    List<CourseLesson> findLivesBetween(@Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to);
}
