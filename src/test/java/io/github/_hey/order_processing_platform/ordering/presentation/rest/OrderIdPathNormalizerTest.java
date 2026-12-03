package io.github._hey.order_processing_platform.ordering.presentation.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OrderIdPathNormalizerTest {

    @Test
    void returnsCanonicalUuidUnchanged() {
        assertThat(OrderIdPathNormalizer.normalize("00000000-0000-0000-0000-000000000001"))
                .isEqualTo("00000000-0000-0000-0000-000000000001");
    }

    @Test
    void normalizesUppercaseUuidToLowercase() {
        assertThat(OrderIdPathNormalizer.normalize("00000000-0000-0000-0000-0000000000AB"))
                .isEqualTo("00000000-0000-0000-0000-0000000000ab");
    }

    @Test
    void rejectsNonUuid() {
        assertThatThrownBy(() -> OrderIdPathNormalizer.normalize("not-a-uuid"))
                .isInstanceOf(InvalidRequestParameterException.class)
                .hasMessage("orderId must be a valid UUID");
    }

    @Test
    void rejectsNonCanonicalUuid() {
        assertThatThrownBy(() -> OrderIdPathNormalizer.normalize("1-1-1-1-1"))
                .isInstanceOf(InvalidRequestParameterException.class)
                .hasMessage("orderId must be a valid UUID");
    }
}
