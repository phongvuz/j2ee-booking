package com.booking.internal;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

public class ServiceHttp {
    static final String TOKEN_HEADER = "X-Service-Token";
    private static final Logger log = LoggerFactory.getLogger(ServiceHttp.class);
    private final RestClient client;

    public ServiceHttp(String secret) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().requestFactory(factory).defaultHeader(TOKEN_HEADER, secret).build();
    }

    public <T> T request(HttpMethod method, String url, Object body, Class<T> type) {
        try {
            var request = client.method(method).uri(URI.create(url));
            var response = (body == null ? request : request.body(body)).retrieve().toEntity(type);
            if (!response.getStatusCode().is2xxSuccessful() || (type != Void.class && response.getBody() == null)) {
                throw unavailable();
            }
            return response.getBody();
        } catch (RestClientResponseException failure) {
            int status = failure.getStatusCode().value();
            if (status == 400 || status == 404 || status == 409) {
                ProblemDetail detail;
                try {
                    detail = failure.getResponseBodyAs(ProblemDetail.class);
                } catch (RestClientException ignored) {
                    detail = null;
                }
                throw new ResponseStatusException(failure.getStatusCode(),
                        detail == null ? "Service nội bộ từ chối thao tác." : detail.getDetail());
            }
            throw unavailable();
        } catch (RestClientException failure) {
            throw unavailable();
        }
    }

    /** Giữ khóa phía service sở hữu dữ liệu đến khi giao dịch local commit hoặc rollback. */
    public <T> T guard(String resourceUrl, Class<T> type) {
        for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof RemoteGuard guard && guard.resourceUrl.equals(resourceUrl)) {
                return type.cast(guard.response);
            }
        }
        String url = resourceUrl + "/" + UUID.randomUUID();
        var guard = new RemoteGuard(resourceUrl, url);
        // Đăng ký mở khóa trước khi gọi để xử lý cả trường hợp server trả lời quá muộn.
        TransactionSynchronizationManager.registerSynchronization(guard);
        T response = request(HttpMethod.PUT, url, null, type);
        guard.response = response;
        return response;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ dữ liệu nội bộ không sẵn sàng.");
    }

    private class RemoteGuard implements TransactionSynchronization {
        private final String resourceUrl;
        private final String lockUrl;
        private Object response;

        RemoteGuard(String resourceUrl, String lockUrl) {
            this.resourceUrl = resourceUrl;
            this.lockUrl = lockUrl;
        }

        @Override
        public void afterCompletion(int status) {
            if (status == STATUS_UNKNOWN) {
                log.error("Không rõ kết quả giao dịch; giữ khóa nội bộ {}", lockUrl);
                return;
            }
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    request(HttpMethod.DELETE, lockUrl, null, Void.class);
                    return;
                } catch (ResponseStatusException ignored) {
                    // DELETE dùng đúng mã khóa nên gọi lại an toàn.
                }
            }
            log.error("Không mở được khóa nội bộ {}", lockUrl);
        }
    }
}
