package AuthService.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
public class SigningKeyConfig {
    @Bean
    public RSAKey signingKey(@Value("${auth.key-file}") String location) throws Exception {
        Path file = Path.of(location).toAbsolutePath().normalize();
        Files.createDirectories(file.getParent());
        // Khóa file phụ để hai JVM không đọc phải private key đang ghi dở.
        try (var channel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE); var ignored = channel.lock()) {
            if (!Files.exists(file)) {
                RSAKey generated = new RSAKeyGenerator(2048).generate();
                generated = new RSAKey.Builder(generated).keyID(generated.computeThumbprint().toString())
                        .algorithm(com.nimbusds.jose.JWSAlgorithm.RS256).keyUse(com.nimbusds.jose.jwk.KeyUse.SIGNATURE).build();
                if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                    Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                    Files.writeString(file, generated.toJSONString(), StandardCharsets.UTF_8);
                } else {
                    Files.writeString(file, generated.toJSONString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                }
            }
        }
        RSAKey key = RSAKey.parse(Files.readString(file, StandardCharsets.UTF_8));
        if (!key.isPrivate() || key.toRSAPublicKey().getModulus().bitLength() < 2048 || key.getKeyID() == null) {
            throw new IllegalStateException("AUTH_KEY_FILE phải chứa RSA private JWK từ 2048 bit và kid.");
        }
        return key;
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    @Bean
    PasswordEncoder passwords() { return new BCryptPasswordEncoder(12); }
}
