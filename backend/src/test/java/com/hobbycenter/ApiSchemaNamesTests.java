package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

/**
 * Control de calidad: los esquemas de OpenAPI usan el nombre simple de la clase, así que dos DTO
 * con el mismo nombre en módulos distintos se pisan en silencio en el cliente generado (pasó con
 * PersonView y StatusCountView). Todos los records cuyo nombre acaba en View, Request o Response
 * tienen que tener un nombre único.
 */
class ApiSchemaNamesTests {

	@Test
	void dtoRecordNamesAreUnique() {
		var scanner = new ClassPathScanningCandidateComponentProvider(false) {
			@Override
			protected boolean isCandidateComponent(
					org.springframework.beans.factory.annotation.AnnotatedBeanDefinition beanDefinition) {
				return true;
			}
		};
		scanner.addIncludeFilter(new AssignableTypeFilter(Record.class));
		Map<String, List<String>> byName = scanner.findCandidateComponents("com.hobbycenter")
			.stream()
			.map((d) -> d.getBeanClassName())
			.filter((n) -> n != null && !n.contains("Test"))
			.filter((n) -> {
				String simple = n.substring(Math.max(n.lastIndexOf('.'), n.lastIndexOf('$')) + 1);
				return simple.endsWith("View") || simple.endsWith("Request") || simple.endsWith("Response");
			})
			.collect(Collectors.groupingBy((n) -> n.substring(Math.max(n.lastIndexOf('.'), n.lastIndexOf('$')) + 1),
					TreeMap::new, Collectors.toList()));
		Map<String, List<String>> duplicated = byName.entrySet()
			.stream()
			.filter((e) -> e.getValue().size() > 1)
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, TreeMap::new));
		assertThat(byName).isNotEmpty();
		assertThat(duplicated).as("DTO con el mismo nombre en varios sitios (se pisan en el cliente generado)")
			.isEmpty();
	}

}
