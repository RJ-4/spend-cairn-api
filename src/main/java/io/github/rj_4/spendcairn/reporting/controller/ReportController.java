package io.github.rj_4.spendcairn.reporting.controller;

import io.github.rj_4.spendcairn.reporting.dto.request.BreakdownRequest;
import io.github.rj_4.spendcairn.reporting.dto.request.ComparisonRequest;
import io.github.rj_4.spendcairn.reporting.dto.request.SummaryRequest;
import io.github.rj_4.spendcairn.reporting.dto.request.TrendRequest;
import io.github.rj_4.spendcairn.reporting.dto.response.BreakdownResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.ComparisonResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.SummaryResponse;
import io.github.rj_4.spendcairn.reporting.dto.response.TrendResponse;
import io.github.rj_4.spendcairn.reporting.mapper.BreakdownResponseMapper;
import io.github.rj_4.spendcairn.reporting.mapper.ComparisonResponseMapper;
import io.github.rj_4.spendcairn.reporting.mapper.SummaryResponseMapper;
import io.github.rj_4.spendcairn.reporting.mapper.TrendResponseMapper;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import io.github.rj_4.spendcairn.reporting.service.ComparisonResolver;
import io.github.rj_4.spendcairn.reporting.service.PeriodResolver;
import io.github.rj_4.spendcairn.reporting.service.ReportingService;
import java.time.YearMonth;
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
    private final ComparisonResolver comparisonResolver;
    private final ComparisonResponseMapper comparisonResponseMapper;

    private final TrendResponseMapper trendResponseMapper;

    /**
     * Creates the controller.
     *
     * @param periodResolver           checks the period and turns it into two days
     * @param reportingService         adds up the expenses
     * @param summaryResponseMapper    turns what the service gives into the answer
     * @param breakdownResponseMapper  does the same for the breakdown
     * @param trendResponseMapper      does the same for the trend
     * @param comparisonResolver       checks the months of a comparison and turns them into days
     * @param comparisonResponseMapper turns the comparison into the answer
     *
     * Throws no exceptions.
     */
    ReportController(PeriodResolver periodResolver, ReportingService reportingService,
            SummaryResponseMapper summaryResponseMapper, BreakdownResponseMapper breakdownResponseMapper,
            TrendResponseMapper trendResponseMapper, ComparisonResolver comparisonResolver,
            ComparisonResponseMapper comparisonResponseMapper) {
        this.periodResolver = periodResolver;
        this.reportingService = reportingService;
        this.summaryResponseMapper = summaryResponseMapper;
        this.breakdownResponseMapper = breakdownResponseMapper;
        this.trendResponseMapper = trendResponseMapper;
        this.comparisonResolver = comparisonResolver;
        this.comparisonResponseMapper = comparisonResponseMapper;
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

    /**
     * {@code GET /api/v1/reports/trend}: gives what the user of the session spent on each day of a month
     * and in each month of its year, in both views (ANA-2, ANA-6). Parameters that it does not know are
     * ignored.
     *
     * @param userId  the user of the session
     * @param request the parameter of the address, as {@link TrendRequestResolver} reads it
     * @return the trend of the month
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link PeriodResolver#month} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read
     */
    @GetMapping("/trend")
    TrendResponse trend(@AuthenticationPrincipal UUID userId, TrendRequest request) {
        YearMonth month = periodResolver.month(request.month());
        return trendResponseMapper.response(reportingService.trend(userId, periodResolver.monthDays(month),
                periodResolver.yearDays(month)));
    }

    /**
     * {@code GET /api/v1/reports/comparison}: compares a month of the user of the session with the month
     * before, or with the same month of an earlier year, in both views (ANA-3 to ANA-6). Parameters that it
     * does not know are ignored.
     *
     * @param userId  the user of the session
     * @param request the parameters of the address, as {@link ComparisonRequestResolver} reads them
     * @return the comparison of the two months
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link ComparisonResolver#resolve} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read
     */
    @GetMapping("/comparison")
    ComparisonResponse comparison(@AuthenticationPrincipal UUID userId, ComparisonRequest request) {
        return comparisonResponseMapper.response(reportingService.comparison(userId,
                comparisonResolver.resolve(request.month(), request.with())));
    }
}
