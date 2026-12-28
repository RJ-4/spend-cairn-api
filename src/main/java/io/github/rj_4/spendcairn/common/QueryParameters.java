package io.github.rj_4.spendcairn.common;

import org.springframework.web.context.request.NativeWebRequest;

/** Reads the query parameters of an address as they were sent, for the request records of the API. */
public final class QueryParameters {

    /**
     * Prevents instances, because the class has only a static method.
     *
     * Throws no exceptions.
     */
    private QueryParameters() {
    }

    /**
     * Gives the text of a parameter that may be sent once.
     *
     * @param request the request
     * @param name    the name of the parameter
     * @return the value, or every value joined by a comma if it was sent more than once, which the check
     *         of the service must refuse, or null if it was not sent
     *
     * Throws no exceptions of its own. An address that the server cannot take apart makes the reading of
     * the parameters fail.
     */
    public static String single(NativeWebRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? null : String.join(",", values);
    }
}
