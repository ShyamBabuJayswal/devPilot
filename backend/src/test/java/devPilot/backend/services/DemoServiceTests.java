package devPilot.backend.services;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DemoServiceTests {
    @Test
    void oneHomeIsOneVisitor() {
        assertThat(DemoService.network("2001:db8:1:2::1")).isEqualTo(DemoService.network("2001:db8:1:2:ffff::9"))
                .isNotEqualTo(DemoService.network("2001:db8:1:3::1"));
        assertThat(DemoService.network("198.51.100.7")).isEqualTo("198.51.100.7");
        assertThat(DemoService.network("not:an:address")).isEqualTo("not:an:address");
    }
}
