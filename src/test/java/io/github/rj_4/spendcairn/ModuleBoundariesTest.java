package io.github.rj_4.spendcairn;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * The borders between the modules (design section 2.3). A module is a package directly under the
 * application's own. Other modules may use the classes in its root package, and those of a package
 * marked with {@code @NamedInterface}, and nothing else.
 */
class ModuleBoundariesTest {

    /**
     * Checks that no module uses what another one keeps to itself, such as its repository, and that no
     * two modules need each other. Java allows both, because a class is public to use it from another
     * package of its own module.
     *
     * @throws org.springframework.modulith.core.Violations if a border is crossed
     */
    @Test
    void aModuleUsesOnlyWhatAnotherExposes() {
        ApplicationModules.of(SpendCairnApplication.class).verify();
    }
}
