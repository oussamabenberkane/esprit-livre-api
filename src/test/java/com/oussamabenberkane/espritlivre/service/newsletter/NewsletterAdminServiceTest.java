package com.oussamabenberkane.espritlivre.service.newsletter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class NewsletterAdminServiceTest {

    @Test
    void cell_defusesFormulasButKeepsPhoneNumbers() {
        assertThat(NewsletterAdminService.cell("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(NewsletterAdminService.cell("+213550123456")).isEqualTo("+213550123456");
        assertThat(NewsletterAdminService.cell("Benali; Kaci")).isEqualTo("\"Benali; Kaci\"");
        assertThat(NewsletterAdminService.cell(null)).isEmpty();
    }

    @Test
    void readEmails_findsTheEmailColumnWhateverTheTool() throws Exception {
        String brevo = "﻿EMAIL;FIRSTNAME\nA@x.dz;Amina\nnot-an-email;B\nb@y.dz;Bilal\na@x.dz;dup\n";
        assertThat(NewsletterAdminService.readEmails(new ByteArrayInputStream(brevo.getBytes(StandardCharsets.UTF_8)))).containsExactly("a@x.dz", "b@y.dz");

        String klaviyo = "Id,First Name,Email,Reason\n1,Amina,c@z.dz,unsubscribed\n";
        assertThat(NewsletterAdminService.readEmails(new ByteArrayInputStream(klaviyo.getBytes(StandardCharsets.UTF_8)))).containsExactly("c@z.dz");

        String bare = "d@w.dz\ne@w.dz\n";
        assertThat(NewsletterAdminService.readEmails(new ByteArrayInputStream(bare.getBytes(StandardCharsets.UTF_8)))).containsExactly("d@w.dz", "e@w.dz");
    }
}
