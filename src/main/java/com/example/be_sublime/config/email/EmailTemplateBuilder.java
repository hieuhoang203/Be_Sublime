package com.example.be_sublime.config.email;

import org.springframework.stereotype.Component;

/**
 * Generates responsive, email-client-safe HTML templates styled in Sublime's
 * authentic Spotify dark-mode aesthetic (#000000 canvas, #121212 card, #1ed760 accent).
 */
@Component
public class EmailTemplateBuilder {

    private static final String LOGO_URL =
            "https://res.cloudinary.com/hieuhv203/image/upload/v1714844039/assetHtml/lejvnpsmmpclqjlcnfpz.png";

    private String escapeHtml(String input) {
        if (input == null) return "";
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String wrapLayout(String badgeText, String headline, String bodyHtml, String ctaLabel, String ctaUrl) {
        String ctaBlock = (ctaLabel != null && !ctaLabel.isBlank() && ctaUrl != null && !ctaUrl.isBlank())
                ? """
                  <tr>
                    <td align="center" style="padding: 28px 0 8px 0;">
                      <a href="%s" target="_blank" style="display:inline-block;background-color:#1ed760;color:#000000;font-weight:800;font-size:14px;text-decoration:none;padding:14px 34px;border-radius:999px;letter-spacing:0.2px;">
                        %s
                      </a>
                    </td>
                  </tr>
                  """.formatted(escapeHtml(ctaUrl), escapeHtml(ctaLabel))
                : "";

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background-color:#000000;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#ffffff;">
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background-color:#000000;padding:36px 16px;">
                    <tr>
                      <td align="center">
                        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:560px;background-color:#121212;border-radius:16px;border:1px solid #262626;overflow:hidden;">
                          <!-- Top Spotify Green Accent Bar -->
                          <tr>
                            <td style="height:4px;background:linear-gradient(90deg,#1db954,#1ed760,#10b981);"></td>
                          </tr>
                          <!-- Brand Header -->
                          <tr>
                            <td align="center" style="padding:32px 32px 12px 32px;">
                              <table role="presentation" cellpadding="0" cellspacing="0">
                                <tr>
                                  <td style="width:40px;height:40px;border-radius:50%%;background-color:#1ed760;text-align:center;vertical-align:middle;">
                                    <img src="%s" alt="Sublime" width="24" height="24" style="display:block;margin:0 auto;border-radius:50%%;" />
                                  </td>
                                  <td style="padding-left:10px;font-size:22px;font-weight:900;color:#ffffff;letter-spacing:-0.5px;">
                                    Sublime
                                  </td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <!-- Badge + Headline -->
                          <tr>
                            <td align="center" style="padding:8px 32px 0 32px;">
                              <span style="display:inline-block;background-color:rgba(30,215,96,0.14);color:#1ed760;font-size:11px;font-weight:800;text-transform:uppercase;letter-spacing:1.2px;padding:5px 14px;border-radius:999px;">
                                %s
                              </span>
                              <h1 style="margin:16px 0 0 0;font-size:26px;line-height:1.25;font-weight:800;color:#ffffff;letter-spacing:-0.4px;">
                                %s
                              </h1>
                            </td>
                          </tr>
                          <!-- Main Content -->
                          <tr>
                            <td style="padding:22px 36px 10px 36px;font-size:15px;line-height:1.65;color:#b3b3b3;">
                              %s
                            </td>
                          </tr>
                          <!-- Optional CTA -->
                          %s
                          <!-- Footer -->
                          <tr>
                            <td style="padding:28px 36px 28px 36px;">
                              <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="border-top:1px solid #262626;padding-top:20px;">
                                <tr>
                                  <td align="center" style="font-size:12px;color:#737373;line-height:1.6;">
                                    Sent with ♪ from <strong style="color:#ffffff;">Sublime Music</strong><br/>
                                    Listening is everything. If you did not expect this email, you can safely ignore it.
                                  </td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(
                escapeHtml(headline),
                LOGO_URL,
                escapeHtml(badgeText),
                escapeHtml(headline),
                bodyHtml,
                ctaBlock
        );
    }

    public String buildOtpEmail(String recipientName, String otpCode) {
        String body = """
                <p style="margin:0 0 16px 0;">Hi <strong style="color:#ffffff;">%s</strong>,</p>
                <p style="margin:0 0 20px 0;">We received a request to reset your Sublime account password. Use the 6-digit verification code below:</p>
                <div style="background-color:#181818;border:1px solid #2a2a2a;border-radius:12px;padding:22px;text-align:center;margin:20px 0;">
                  <span style="font-size:36px;font-weight:900;letter-spacing:10px;color:#1ed760;font-family:'Courier New',monospace;">%s</span>
                </div>
                <p style="margin:0;font-size:13px;color:#8a8a8a;">This code is valid for a limited time. Never share this OTP with anyone.</p>
                """.formatted(escapeHtml(recipientName), escapeHtml(otpCode));

        return wrapLayout("Security Verification", "Reset your password", body, null, null);
    }

    public String buildWelcomeEmail(String name, boolean isArtist, String frontendUrl) {
        if (isArtist) {
            String body = """
                    <p style="margin:0 0 14px 0;">Hi <strong style="color:#ffffff;">%s</strong>,</p>
                    <p style="margin:0 0 14px 0;">Thank you for applying to <strong style="color:#ffffff;">Sublime for Artists</strong>! Your creator profile is currently <strong style="color:#fbbf24;">pending review</strong> by our team.</p>
                    <p style="margin:0;">As soon as your account is approved, we will send you a confirmation email so you can upload tracks, publish albums, and connect with listeners.</p>
                    """.formatted(escapeHtml(name));
            return wrapLayout("Sublime for Artists", "Application Received", body, "Explore Sublime", frontendUrl);
        }

        String body = """
                <p style="margin:0 0 14px 0;">Welcome aboard, <strong style="color:#ffffff;">%s</strong>!</p>
                <p style="margin:0 0 14px 0;">Your Sublime account is ready. Stream tracks with real-time <strong style="color:#ffffff;">Audio FX Studio</strong>, mix cozy ambient sounds, pin <strong style="color:#ffffff;">Song Moments</strong>, and discover your live <strong style="color:#ffffff;">Sound DNA</strong>.</p>
                """.formatted(escapeHtml(name));
        return wrapLayout("Welcome to Sublime", "Listening is everything.", body, "Start Listening", frontendUrl);
    }

    public String buildArtistStatusEmail(String artistName, boolean approved, String frontendUrl) {
        if (approved) {
            String body = """
                    <p style="margin:0 0 14px 0;">Congratulations <strong style="color:#ffffff;">%s</strong>!</p>
                    <p style="margin:0 0 14px 0;">Your <strong style="color:#1ed760;">Sublime for Artists</strong> account has been officially <strong style="color:#1ed760;">approved</strong>.</p>
                    <p style="margin:0;">You can now log in to Artist Studio, upload MP3 tracks & cover art directly to Cloudinary, and track your listener analytics.</p>
                    """.formatted(escapeHtml(artistName));
            return wrapLayout("Artist Approved", "You're live on Sublime!", body, "Open Artist Studio", frontendUrl + "/login");
        }

        String body = """
                <p style="margin:0 0 14px 0;">Hi <strong style="color:#ffffff;">%s</strong>,</p>
                <p style="margin:0;">Your Sublime account status has been updated to <strong style="color:#f15e6c;">Suspended</strong>. If you believe this is a mistake, please contact the Sublime support team.</p>
                """.formatted(escapeHtml(artistName));
        return wrapLayout("Account Notice", "Account status updated", body, null, null);
    }

    public String buildSongModerationEmail(String artistName, String songTitle, String coverUrl, boolean approved, String frontendUrl) {
        String coverBlock = (coverUrl != null && !coverUrl.isBlank())
                ? """
                  <div style="text-align:center;margin:18px 0;">
                    <img src="%s" alt="%s" width="160" height="160" style="border-radius:10px;object-fit:cover;border:1px solid #2a2a2a;" />
                  </div>
                  """.formatted(escapeHtml(coverUrl), escapeHtml(songTitle))
                : "";

        if (approved) {
            String body = """
                    <p style="margin:0 0 12px 0;">Great news, <strong style="color:#ffffff;">%s</strong>!</p>
                    %s
                    <p style="margin:0;">Your track <strong style="color:#1ed760;">"%s"</strong> has been approved and is now streaming live on Sublime for all listeners.</p>
                    """.formatted(escapeHtml(artistName), coverBlock, escapeHtml(songTitle));
            return wrapLayout("Track Published", "Your track is live!", body, "Listen on Sublime", frontendUrl);
        }

        String body = """
                <p style="margin:0 0 12px 0;">Hi <strong style="color:#ffffff;">%s</strong>,</p>
                <p style="margin:0;">Your track <strong style="color:#ffffff;">"%s"</strong> was not approved during moderation. Please review your audio quality or metadata and submit again.</p>
                """.formatted(escapeHtml(artistName), escapeHtml(songTitle));
        return wrapLayout("Moderation Update", "Track needs revision", body, "Open Artist Studio", frontendUrl + "/artist/songs");
    }

    public String buildCustomEmail(String badge, String headline, String message, String ctaLabel, String ctaUrl) {
        String formattedMsg = escapeHtml(message).replace("\n", "<br/>");
        String body = "<p style=\"margin:0;white-space:pre-line;\">" + formattedMsg + "</p>";
        return wrapLayout(
                (badge != null && !badge.isBlank()) ? badge : "Sublime Update",
                (headline != null && !headline.isBlank()) ? headline : "News from Sublime",
                body,
                ctaLabel,
                ctaUrl
        );
    }

}
