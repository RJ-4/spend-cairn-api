package io.github.rj_4.spendcairn.reporting.controller;

import io.github.rj_4.spendcairn.reporting.dto.request.BreakdownRequest;
import io.github.rj_4.spendcairn.reporting.dto.request.SummaryRequest;
import io.github.rj_4.spendcairn.reporting.dto.response.BreakdownResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.SummaryResponse;
import io.github.rj_4.spendcairn.reporting.mapper.BreakdownResponseMapper;
import io.github.rj_4.spendcairn.reporting.mapper.SummaryResponseMapper;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.service.PeriodResolver;
import io.github.rj_4.spendcairn.reporting.service.ReportingService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The endpoints of the reports (design section 4). */
@RestController
@RequestMapping("/api/v1/reports")
class ReportController {

    private final PeriodResolver periodResolver;
    private final ReportingService reportingService;
    private final SummaryResponseMapper summaryResponseMapper;
    private final BreakdownResponseMapper breakdownResponseMapper;

    /**
     * Creates the controller.
     *
     * @param periodResolver          checks the period and turns it into two days
     * @param reportingService        adds up the expenses
     * @param summaryResponseMapper   turns what the service gives into the answer
     * @param breakdownResponseMapper does the same for the breakdown
     *
     * Throws no exceptions.
     */
    ReportController(PeriodResolver periodResolver, ReportingService reportingService,
            SummaryResponseMapper summaryResponseMapper, BreakdownResponseMapper breakdownResponseMapper) {
        this.periodResolver = periodResolver;
        this.reportingService = reportingService;
        this.summaryResponseMapper = summaryResponseMapper;
        this.breakdownResponseMapper = breakdownResponseMapper;
    }

    /**
     * {@code GET /api/v1/reports/summary}: gives what the home screen shows of a period of the user of
     * the session (HOME-1 to HOME-4, HOME-6). Parameters that it does not know are ignored.
     *
     * @param userId  the user of the session
     * @param request the parameters of the address, as {@link SummaryRequestResolver} reads them
     * @return the totals and the categories of the period
     * @throws io.github.rj_4.spendcairn.common.ApiException as
     *         {@link PeriodResolver#resolve(String, String, String, String)} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read
     */
    @GetMapping("/summary")
    SummaryResponse summary(@AuthenticationPrincipal UUID userId, SummaryRequest request) {
        DateRange range = periodResolver.resolve(request.period(), request.from(), request.to(), request.back());
        return summaryResponseMapper.response(reportingService.summary(userId, range));
    }

    /**
     * {@code GET /api/v1/reports/breakdown}: gives the amount and percentage of each category in a period
     * of the user of the session, in both views (ANA-1, ANA-6). Parameters that it does not know are
     * ignored.
     *
     * @param userId  the user of the session
     * @param request the parameters of the address, as {@link BreakdownRequestResolver} reads them
     * @return the breakdown of the period
     * @throws io.github.rj_4.spendcairn.common.ApiException as
     *         {@link PeriodResolver#resolve(String, String, String)} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read
     */
    @GetMapping("/breakdown")
    BreakdownResponse breakdown(@AuthenticationPrincipal UUID userId, BreakdownRequest request) {
        DateRange range = periodResolver.resolve(request.period(), request.from(), request.to());
        return breakdownResponseMapper.response(reportingService.breakdown(userId, range));
    }
}
