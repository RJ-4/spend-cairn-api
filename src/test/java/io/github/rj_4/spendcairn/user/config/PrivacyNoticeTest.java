package io.github.rj_4.spendcairn.user.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.user.model.PrivacyNotice;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** The text of the privacy notice (PRIV-1, PRIV-2). */
class PrivacyNoticeTest {

    private final PrivacyNotice privacyNotice = new PrivacyNoticeConfig().privacyNotice();

    /**
     * Checks that the text cannot change without somebody looking at its version: the version and a
     * fingerprint of the text are written here, and both must fit.
     *
     * @throws NoSuchAlgorithmException if Java has no SHA-256
     */
    @Test
    void priv2TheTextCannotChangeWithoutItsVersionBeingSeen() throws NoSuchAlgorithmException {
        String text = privacyNotice.title() + "\n" + String.join("\n", privacyNotice.paragraphs());
        String fingerprint = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));

        assertThat("version " + privacyNotice.version() + ", text " + fingerprint)
                .as("The notice changed. If its meaning changed, raise the version, so that users accept it "
                        + "again (design section 4). Then write the version and the fingerprint here.")
                .isEqualTo("version 2, text 38cd3ea19d1e1a7088d00068646351e4ff19d1fe3090755ef45681dc629abbd8");
    }

    /**
     * Checks that the notice says what PRIV-1 requires of it.
     *
     * @throws AssertionError if one of them is missing
     */
    @Test
    void priv1TheNoticeSaysWhatIsRequired() {
        assertThat(String.join("\n", privacyNotice.paragraphs()))
                .contains("private hobby project")
                .contains("18 or older")
                .contains("What is stored")
                .contains("AI provider outside India", "placeholders")
                .contains("delete your account", "under Profile")
                .contains("Backup copies", "7 days")
                .contains("do not type sensitive details");
    }
}
