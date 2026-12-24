package com.cocky.cockyserver.domain.round;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class RoundSubtypesTest {

    @Test
    void 주제_순번_1부터_8까지_모두_후보가_5개_이상이고_중복이_없다() {
        for (int order = 1; order <= 8; order++) {
            var candidates = RoundSubtypes.CANDIDATES.get(order);
            assertThat(candidates).as("topic_order=%d", order).isNotNull().hasSizeGreaterThanOrEqualTo(5);
            assertThat(new HashSet<>(candidates)).hasSameSizeAs(candidates);
        }
    }
}
