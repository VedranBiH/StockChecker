package com.stockchecker;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import jakarta.mail.*;
import jakarta.mail.internet.*;

import java.io.FileInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class StockChecker {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final long COOLDOWN_MS = 60 * 60 * 1000L; // 1 hour between notifications

    private static String url;
    private static int intervalMinutes;
    private static String gmailUser;
    private static String gmailAppPassword;
    private static String notifyEmail;

    private static final AtomicBoolean inCooldown = new AtomicBoolean(false);
    private static long lastNotifiedAt = 0;

    public static void main(String[] args) throws Exception {
        Properties config = loadConfig();

        url              = config.getProperty("url");
        intervalMinutes  = Integer.parseInt(
                System.getProperty("interval",
                    config.getProperty("check_interval_minutes", "5")).trim());
        gmailUser        = config.getProperty("gmail_user");
        gmailAppPassword = config.getProperty("gmail_app_password");
        notifyEmail      = config.getProperty("notify_email");

        System.out.println("=== Quince Stock Checker ===");
        System.out.println("Monitoring  : " + url);
        System.out.println("Interval    : every " + intervalMinutes + " minute(s)");
        System.out.println("Notify      : " + notifyEmail);
        System.out.println("Started     : " + now());
        System.out.println("============================\n");

        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(StockChecker::checkStock, 0, intervalMinutes, TimeUnit.MINUTES);

        // Block main thread so the app keeps running
        Thread.currentThread().join();
    }

    private static void checkStock() {
        // Lift cooldown after 1 hour so we re-alert if it goes out and back in stock again
        if (inCooldown.get() && System.currentTimeMillis() - lastNotifiedAt > COOLDOWN_MS) {
            inCooldown.set(false);
            System.out.println("[" + now() + "] Cooldown lifted — resuming checks.");
        }

        if (inCooldown.get()) {
            System.out.println("[" + now() + "] In cooldown — notification already sent. Waiting.");
            return;
        }

        try {
            Document doc = Jsoup.connect(url)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                               "AppleWebKit/537.36 (KHTML, like Gecko) " +
                               "Chrome/124.0.0.0 Safari/537.36")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .timeout(20_000)
                    .get();

            // "Sold out" label present → still unavailable
            boolean soldOutLabel = !doc.getElementsContainingOwnText("Sold out").isEmpty();

            // Add-to-bag button disabled → still unavailable
            boolean addButtonDisabled = doc.select("button[disabled]").stream()
                    .anyMatch(el -> el.text().toLowerCase().contains("add"));

            boolean inStock = !soldOutLabel && !addButtonDisabled;

            if (inStock) {
                System.out.println("[" + now() + "] *** IN STOCK! Sending email notification... ***");
                sendEmail();
                inCooldown.set(true);
                lastNotifiedAt = System.currentTimeMillis();
            } else {
                System.out.println("[" + now() + "] Still out of stock.");
            }

        } catch (Exception e) {
            System.out.println("[" + now() + "] ERROR fetching page: " + e.getMessage());
        }
    }

    private static void sendEmail() throws MessagingException {
        Properties props = new Properties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.host", "smtp.gmail.com");
        props.put("mail.smtp.port", "587");

        Session session = Session.getInstance(props, new Authenticator() {
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(gmailUser, gmailAppPassword);
            }
        });

        Message message = new MimeMessage(session);
        message.setFrom(new InternetAddress(gmailUser));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(notifyEmail));
        message.setSubject("[Stock Alert] Quince Belt is back in stock!");
        message.setText(
            "Good news! The item you are tracking appears to be back in stock.\n\n" +
            "URL: " + url + "\n\n" +
            "Detected at: " + now() + "\n\n" +
            "Go grab it before it sells out again!\n\n" +
            "-- Stock Checker"
        );

        Transport.send(message);
        System.out.println("[" + now() + "] Email sent to " + notifyEmail);
    }

    private static Properties loadConfig() throws IOException {
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream("config.properties")) {
            props.load(fis);
        } catch (IOException e) {
            throw new IOException(
                "config.properties not found. Run the app from the StockChecker directory, " +
                "or place config.properties next to the JAR file.", e);
        }
        return props;
    }

    private static String now() {
        return LocalDateTime.now().format(FORMATTER);
    }
}
