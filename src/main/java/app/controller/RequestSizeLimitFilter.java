package app.controller;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import app.exception.PayloadTooLargeException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

@Order(-150)
@Component
public class RequestSizeLimitFilter extends OncePerRequestFilter {
    public static final int MAX_BODY_BYTES = 64 * 1024;
    private static final int STATUS_PAYLOAD_TOO_LARGE = 413;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            writePayloadTooLarge(response);
            return;
        }

        try {
            filterChain.doFilter(new LimitedBodyRequestWrapper(request, MAX_BODY_BYTES), response);
        } catch (PayloadTooLargeException exception) {
            if (!response.isCommitted()) {
                writePayloadTooLarge(response);
            }
        }
    }

    private void writePayloadTooLarge(HttpServletResponse response) throws IOException {
        response.setStatus(STATUS_PAYLOAD_TOO_LARGE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json; charset=utf-8");
        response.getWriter().write(
                "{\"error\":\"Размер тела запроса превышает лимит в " + MAX_BODY_BYTES + " байт\"}");
    }

    private static final class LimitedBodyRequestWrapper extends HttpServletRequestWrapper {
        private final int maxBytes;
        private ServletInputStream limitedStream;

        private LimitedBodyRequestWrapper(HttpServletRequest request, int maxBytes) {
            super(request);
            this.maxBytes = maxBytes;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (limitedStream == null) {
                limitedStream = new LimitedServletInputStream(super.getInputStream(), maxBytes);
            }
            return limitedStream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String encoding = getCharacterEncoding() != null
                    ? getCharacterEncoding()
                    : StandardCharsets.UTF_8.name();
            return new BufferedReader(new InputStreamReader(getInputStream(), encoding));
        }
    }

    private static final class LimitedServletInputStream extends ServletInputStream {
        private final ServletInputStream delegate;
        private final int maxBytes;
        private long totalRead;

        private LimitedServletInputStream(ServletInputStream delegate, int maxBytes) {
            this.delegate = delegate;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = delegate.read();
            if (value != -1) {
                incrementAndCheck(1);
            }
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int bytesRead = delegate.read(b, off, len);
            if (bytesRead > 0) {
                incrementAndCheck(bytesRead);
            }
            return bytesRead;
        }

        @Override
        public boolean isFinished() {
            return delegate.isFinished();
        }

        @Override
        public boolean isReady() {
            return delegate.isReady();
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            delegate.setReadListener(readListener);
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        private void incrementAndCheck(int delta) {
            totalRead += delta;
            if (totalRead > maxBytes) {
                throw new PayloadTooLargeException(
                        "Размер тела запроса превышает лимит в " + maxBytes + " байт");
            }
        }
    }
}
