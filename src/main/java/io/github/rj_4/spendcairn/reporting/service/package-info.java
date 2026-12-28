/**
 * The services of the {@code reporting} module, which other modules may use.
 * {@code ModuleBoundariesTest} enforces that. The module reads the expenses with SQL of its own and uses
 * nothing of the {@code expense} module, which uses it for the period and totals of the list.
 */
@NamedInterface("service")
package io.github.rj_4.spendcairn.reporting.service;

import org.springframework.modulith.NamedInterface;
