package pt.finances.management;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:demo-context")
class DemoApplicationTests {

	@Test
	void contextLoads() {
	}

}
