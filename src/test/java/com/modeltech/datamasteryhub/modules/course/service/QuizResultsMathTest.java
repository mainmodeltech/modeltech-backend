package com.modeltech.datamasteryhub.modules.course.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QuizResultsMathTest {

    @Test
    void averageAndMedian() {
        assertThat(QuizResultsMath.average(List.of(50, 100, 75))).isEqualTo(75);
        assertThat(QuizResultsMath.average(List.of())).isNull();
        assertThat(QuizResultsMath.median(List.of(10, 90, 50))).isEqualTo(50);
        assertThat(QuizResultsMath.median(List.of(40, 60, 80, 100))).isEqualTo(70);
        assertThat(QuizResultsMath.median(List.of())).isNull();
    }

    @Test
    void distributionPutsHundredInTheLastBucket() {
        assertThat(QuizResultsMath.distribution(List.of(0, 19, 20, 59, 60, 79, 80, 100)))
                .containsExactly(2, 1, 1, 2, 2);
    }

    @Test
    void noFlagBelowTheMinimumSample() {
        assertThat(QuizResultsMath.flag(4, 0, 4)).isNull();
    }

    @Test
    void hardEasyAndSuspect() {
        assertThat(QuizResultsMath.flag(10, 3, 4)).isEqualTo(QuizResultsMath.HARD);      // 30 %
        assertThat(QuizResultsMath.flag(20, 20, 0)).isEqualTo(QuizResultsMath.EASY);     // 100 %
        assertThat(QuizResultsMath.flag(10, 7, 2)).isNull();                              // 70 %, rien à signaler
        assertThat(QuizResultsMath.flag(10, 2, 6)).isEqualTo(QuizResultsMath.SUSPECT);   // une fausse réponse écrase la bonne
    }

    @Test
    void successRate() {
        assertThat(QuizResultsMath.successRate(1, 3)).isEqualTo(33);
        assertThat(QuizResultsMath.successRate(0, 0)).isNull();
    }
}
