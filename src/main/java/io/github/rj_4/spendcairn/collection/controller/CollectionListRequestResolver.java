package io.github.rj_4.spendcairn.collection.controller;

import io.github.rj_4.spendcairn.collection.dto.request.CollectionListRequest;
import io.github.rj_4.spendcairn.common.QueryParameters;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Reads the query parameters of the list of collections into a {@link CollectionListRequest}. Spring's own
 * binding of a record would not do, as for the list of expenses.
 */
@Configuration
class CollectionListRequestResolver implements HandlerMethodArgumentResolver, WebMvcConfigurer {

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
     * @return true if it is a {@link CollectionListRequest}
     *
     * Throws no exceptions.
     */
    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == CollectionListRequest.class;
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
    public CollectionListRequest resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
            NativeWebRequest request, WebDataBinderFactory binderFactory) {
        String[] search = request.getParameterValues("search");
        return new CollectionListRequest(QueryParameters.single(request, "period"),
                QueryParameters.single(request, "from"), QueryParameters.single(request, "to"),
                QueryParameters.single(request, "back"), QueryParameters.single(request, "sort"),
                search == null ? null : List.of(search));
    }
}
