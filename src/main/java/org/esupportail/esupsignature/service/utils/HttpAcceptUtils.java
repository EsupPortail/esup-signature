package org.esupportail.esupsignature.service.utils;

import org.springframework.core.ResolvableType;
import org.springframework.http.MediaType;
import org.springframework.http.converter.GenericHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.SmartHttpMessageConverter;
import org.springframework.util.MimeTypeUtils;

import java.util.ArrayList;
import java.util.List;

public final class HttpAcceptUtils {

    private HttpAcceptUtils() {
    }

    public static MediaType[] forResponseType(Class<?> responseType) {
        List<MediaType> mediaTypes = new ArrayList<>();
        for (HttpMessageConverter<?> httpMessageConverter : HttpMessageConverters.forClient().registerDefaults().build()) {
            boolean canRead;
            if (httpMessageConverter instanceof GenericHttpMessageConverter<?> genericHttpMessageConverter) {
                canRead = genericHttpMessageConverter.canRead(responseType, null, null);
            } else if (httpMessageConverter instanceof SmartHttpMessageConverter<?> smartHttpMessageConverter) {
                canRead = smartHttpMessageConverter.canRead(ResolvableType.forClass(responseType), null);
            } else {
                canRead = httpMessageConverter.canRead(responseType, null);
            }
            if (canRead) {
                for (MediaType supportedMediaType : httpMessageConverter.getSupportedMediaTypes(responseType)) {
                    MediaType mediaType = supportedMediaType;
                    if (mediaType.getCharset() != null) {
                        mediaType = new MediaType(mediaType.getType(), mediaType.getSubtype());
                    }
                    if (!mediaTypes.contains(mediaType)) {
                        mediaTypes.add(mediaType);
                    }
                }
            }
        }
        MimeTypeUtils.sortBySpecificity(mediaTypes);
        return mediaTypes.toArray(new MediaType[0]);
    }
}
