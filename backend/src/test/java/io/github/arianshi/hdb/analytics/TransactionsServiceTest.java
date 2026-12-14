package io.github.arianshi.hdb.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.support.AbstractAppTest;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TransactionsServiceTest extends AbstractAppTest {

    @Autowired
    TransactionsService transactions;

    @Test
    void pageSortedByPriceDesc() {
        PageResult page = transactions.page(Filters.none(), "price", "desc", 1, 5);

        assertThat(page.total()).isEqualTo(216);
        assertThat(page.rows()).hasSize(5);
        assertThat(page.rows().get(0).resalePrice()).isEqualTo(745_000);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(5);
    }

    @Test
    void pagesDoNotOverlap() {
        PageResult first = transactions.page(Filters.none(), "price", "asc", 1, 100);
        PageResult second = transactions.page(Filters.none(), "price", "asc", 2, 100);

        assertThat(first.rows()).doesNotContainAnyElementsOf(second.rows());
        assertThat(first.rows()).hasSize(100);
        assertThat(second.rows()).hasSize(100);
    }

    @Test
    void invalidPagingRejected() {
        assertThatThrownBy(() -> transactions.page(Filters.none(), "foo", null, 1, 25))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> transactions.page(Filters.none(), "price", "sideways", 1, 25))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> transactions.page(Filters.none(), "price", null, 0, 25))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> transactions.page(Filters.none(), "price", null, 1, 201))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void csvStreamsAllRows() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        transactions.writeCsv(Filters.none(), out);

        String text = out.toString(StandardCharsets.UTF_8);
        assertThat(text.lines()).hasSize(217);
        assertThat(text).startsWith("month,town,flat_type");
    }
}
