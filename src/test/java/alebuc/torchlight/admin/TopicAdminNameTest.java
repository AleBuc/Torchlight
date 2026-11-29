package alebuc.torchlight.admin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TopicAdminNameTest {

    @ParameterizedTest
    @ValueSource(strings = {"orders", "orders.v1", "ORDERS_2-eu", "_internal", "a"})
    void nameProblem_legalName_isNull(String name) {
        assertThat(TopicAdmin.nameProblem(name)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", ".", "..", "my topic", "commandes/été", "a:b"})
    void nameProblem_illegalName_saysWhy(String name) {
        assertThat(TopicAdmin.nameProblem(name)).isNotBlank();
    }

    @Test
    void nameProblem_tooLong_saysTheLimit() {
        assertThat(TopicAdmin.nameProblem("a".repeat(TopicAdmin.MAX_NAME_LENGTH))).isNull();
        assertThat(TopicAdmin.nameProblem("a".repeat(TopicAdmin.MAX_NAME_LENGTH + 1))).contains("249");
    }
}
