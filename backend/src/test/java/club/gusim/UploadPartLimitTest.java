package club.gusim;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;

/** Part counting happens inside Tomcat, so MockMvc cannot cover it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("memory")
class UploadPartLimitTest {
    @LocalServerPort int port;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws Exception {
        String uploads = Files.createTempDirectory("gusim-part-test").toString();
        registry.add("app.bootstrap.student-number", () -> "20260001");
        registry.add("app.bootstrap.password", () -> ApiContract.PASSWORD);
        registry.add("app.upload-dir", () -> uploads);
    }

    private HttpResponse<String> upload(int files) throws Exception {
        URI base = URI.create("http://localhost:" + port);
        HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        var csrf =
                new ObjectMapper()
                        .readTree(
                                client
                                        .send(
                                                HttpRequest.newBuilder(base.resolve("/api/csrf")).build(),
                                                HttpResponse.BodyHandlers.ofString())
                                        .body());
        StringBuilder body = new StringBuilder();
        body.append("--cut\r\nContent-Disposition: form-data; name=\"category\"\r\n\r\nBOARD\r\n");
        for (int i = 0; i < files; i++)
            body.append("--cut\r\nContent-Disposition: form-data; name=\"files\"; filename=\"")
                    .append(i)
                    .append(".jpg\"\r\nContent-Type: image/jpeg\r\n\r\nx\r\n");
        body.append("--cut--\r\n");
        return client.send(
                HttpRequest.newBuilder(base.resolve("/api/uploads/batch"))
                        .header(csrf.get("headerName").asText(), csrf.get("token").asText())
                        .header("Content-Type", "multipart/form-data; boundary=cut")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void manyFilesReachTheApiAndTheExcessIsAJsonError() throws Exception {
        // Not logged in: 401 proves that all parts were parsed and the controller was reached.
        assertEquals(401, upload(100).statusCode());
        var rejected = upload(500);
        assertEquals(413, rejected.statusCode());
        assertEquals(
                "TOO_MANY_FILES", new ObjectMapper().readTree(rejected.body()).get("code").asText());
    }
}
