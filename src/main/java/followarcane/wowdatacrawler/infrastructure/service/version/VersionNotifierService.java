package followarcane.wowdatacrawler.infrastructure.service.version;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

@Service
@RequiredArgsConstructor
@Slf4j
public class VersionNotifierService {

    @Value("${properties.app.version}")
    private String currentVersion;

    @Value("${properties.app.discord.webhook-url:}")
    private String discordWebhookUrl;

    @Value("${properties.app.discord.health-check-url:}")
    private String healthCheckUrl;

    private final VersionStorageService versionStorage;
    private final RestTemplate restTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void notifyVersionChange() {
        String lastVersion = versionStorage.getLastVersion();

        if (currentVersion == null || currentVersion.isBlank()) {
            log.warn("[VERSION] properties.app.version empty; skipping notify");
            return;
        }

        if (currentVersion.equals(lastVersion)) {
            log.info("[VERSION] Unchanged: {}", currentVersion);
            return;
        }

        log.info("[VERSION] Change detected: {} -> {}", lastVersion, currentVersion);
        sendDiscordNotification(currentVersion, lastVersion == null || lastVersion.isBlank() ? "unknown" : lastVersion);
        versionStorage.saveCurrentVersion(currentVersion);
    }

    private void sendDiscordNotification(String newVersion, String oldVersion) {
        if (!StringUtils.hasText(discordWebhookUrl)) {
            log.debug("Discord webhook URL empty — skipping version notification");
            return;
        }

        String message = createDiscordEmbedMessage(newVersion, oldVersion);
        sendToDiscord(discordWebhookUrl, message);
        log.info("Version change notification sent to Discord: {} -> {}", oldVersion, newVersion);
    }

    private String createDiscordEmbedMessage(String newVersion, String oldVersion) {
        JSONObject embed = new JSONObject();
        embed.put("title", "Azerite Crawler Deployment");
        embed.put("description", String.format(
                "Data crawler has been updated from **%s** to **%s**.", oldVersion, newVersion));
        embed.put("color", 65280);

        JSONObject footer = new JSONObject();
        footer.put("text", "Powered by Azerite!");
        footer.put("icon_url", "https://azerite.app/images/bot-avatar.png");
        embed.put("footer", footer);

        JSONArray embeds = new JSONArray();
        embeds.put(embed);

        JSONObject payload = new JSONObject();
        payload.put("embeds", embeds);
        return payload.toString();
    }

    /**
     * @param message success body (source breakdown) or failure reason
     */
    public void sendHealthCheck(boolean isSuccess, String message) {
        if (!StringUtils.hasText(healthCheckUrl)) {
            return;
        }

        JSONObject embed = new JSONObject();
        if (isSuccess) {
            embed.put("title", "🟢 Crawl Successful");
            embed.put("description", message != null ? message : "OK");
            embed.put("color", 65280);
        } else {
            embed.put("title", "🔴 Crawl Failed");
            embed.put("description", "Error: " + (message != null ? message : "unknown"));
            embed.put("color", 16711680);
        }

        JSONObject footer = new JSONObject();
        footer.put("text", "Powered by Azerite!");
        footer.put("icon_url", "https://azerite.app/images/bot-avatar.png");
        embed.put("footer", footer);

        JSONArray embeds = new JSONArray();
        embeds.put(embed);

        JSONObject payload = new JSONObject();
        payload.put("embeds", embeds);
        sendToDiscord(healthCheckUrl, payload.toString());
    }

    private void sendToDiscord(String webhookUrl, String message) {
        if (!StringUtils.hasText(webhookUrl)) {
            return;
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("Content-Type", "application/json");
            HttpEntity<String> entity = new HttpEntity<>(message, headers);
            ResponseEntity<String> response = restTemplate.exchange(webhookUrl, HttpMethod.POST, entity, String.class);
            if (!response.getStatusCode().is2xxSuccessful()) {
                log.error("Failed to send Discord notification. Response: {}", response.getBody());
            }
        } catch (Exception e) {
            log.error("Failed to send Discord notification: {}", e.getMessage());
        }
    }
}
