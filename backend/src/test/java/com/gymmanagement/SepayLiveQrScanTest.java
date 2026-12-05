package com.gymmanagement;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.gymmanagement.config.MbBankProperties;
import com.gymmanagement.service.VietQrService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test tách riêng (tag "live-qr") để kiểm tra tải ảnh QR thực tế từ https://vietqr.app/img
 * và giải mã quang học bằng ZXing.
 * - KHÔNG chạy trong bộ test mặc định (offline) nhờ excluded.test.groups=live-qr trong pom.xml.
 * - Chạy riêng khi có Internet: .\mvnw.cmd test -Dgroups=live-qr "-Dexcluded.test.groups="
 * - Chỉ sử dụng chuỗi tài khoản giả lập rõ ràng (000000000123), tuyệt đối không dùng số tài khoản thật.
 */
@Tag("live-qr")
class SepayLiveQrScanTest {

    private static final String SYNTHETIC_TEST_ACCOUNT = "000000000123";

    @Test
    void downloadsAndDecodesValidMbBankEmvVietQrFromLiveEndpoint() throws Exception {
        VietQrService qrSvc = new VietQrService(new MbBankProperties(
                "MBBank", SYNTHETIC_TEST_ACCOUNT, "TEST FIXTURE HOLDER", "https://vietqr.app/img", "qronly", 15));
        String qrUrl = qrSvc.buildQrImageUrl(2400000L, "GYM9K4P7W2X8R5M");

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        HttpResponse<byte[]> response = client.send(
                HttpRequest.newBuilder(URI.create(qrUrl)).timeout(Duration.ofSeconds(10)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).isEqualTo(200);
        BufferedImage qrImage = ImageIO.read(new ByteArrayInputStream(response.body()));
        assertThat(qrImage).isNotNull();

        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(qrImage)));
        Result decoded = new MultiFormatReader().decode(bitmap);
        String emvPayload = decoded.getText();

        assertThat(emvPayload)
                .startsWith("000201")
                .contains("970422")
                .contains(SYNTHETIC_TEST_ACCOUNT)
                .contains("2400000")
                .contains("GYM9K4P7W2X8R5M");
    }
}
