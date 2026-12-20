package com.hobbycenter.community.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Los extractos no enseñan lo tapado, ni aunque se corte a la mitad (ADR-193). */
class SpoilersTests {

	@Test
	void hidesWhatIsBetweenBars() {
		assertThat(Spoilers.hide("Ojo: ||muere|| al final y ||vuelve||.")).isEqualTo("Ojo: ▒▒▒ al final y ▒▒▒.");
		assertThat(Spoilers.hide("Ojo: ||muere al fi")).isEqualTo("Ojo: ▒▒▒");
		assertThat(Spoilers.hide("a | b")).isEqualTo("a | b");
		assertThat(Spoilers.hide(null)).isNull();
	}

}
