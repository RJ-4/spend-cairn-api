package io.github.rj_4.spendcairn.expense.controller;

import io.github.rj_4.spendcairn.expense.dto.request.ExpenseListRequest;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Reads the query parameters of the list of expenses into an {@link ExpenseListRequest}. Spring's own
 * binding of a record would not do: it splits {@code category=DINING,HEALTH} into two, reads
 * {@code category=} as none, takes headers and names such as {@code category[0]} as parameters, and
 * answers {@code period.x} with a 500.
 */
@Configuration
class ExpenseListRequestResolver implements HandlerMethodArgumentResolver, WebMvcConfigurer {

    /**
     * Adds this class to those that fill the parameters of a controller's method.
     *
     * @param resolvers the list to add to
     *
     * Throws no exceptions.
     */
    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(this);
    }

    /**
     * Tells whether this class fills a parameter.
     *
     * @param parameter a parameter of a controller's method
     * @return true if it is an {@link ExpenseListRequest}
     *
     * Throws no exceptions.
     */
    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == ExpenseListRequest.class;
    }

    /**
     * Gives the parameters of the address as they were sent. A parameter that it does not know is left
     * out.
     *
     * @param parameter     the parameter to fill
     * @param container     not used
     * @param request       the request
     * @param binderFactory not used
     * @return the parameters
     *
     * Throws no exceptions of its own. An address that the server cannot take apart makes the reading of
     * the parameters fail.
     */
    @Override
    public ExpenseListRequest resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
            NativeWebRequest request, WebDataBinderFactory binderFactory) {
        String[] category = request.getParameterValues("category");
        return new ExpenseListRequest(joined(request, "period"), joined(request, "from"), joined(request, "to"),
                category == null ? null : List.of(category), joined(request, "cursor"));
    }

    /**
     * Gives the text of a parameter that may be sent once.
     *
     * @param request the request
     * @param name    the name of the parameter
     * @return the value, or every value joined by a comma if it was sent more than once, which no check
     *         of the service takes, or null if it was not sent
     *
     * Throws no exceptions of its own, as {@link #resolveArgument} says.
     */
    private static String joined(NativeWebRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? null : String.join(",", values);
    }
}
