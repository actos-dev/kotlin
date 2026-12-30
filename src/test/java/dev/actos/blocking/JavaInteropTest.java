package dev.actos.blocking;

import dev.actos.Page;
import dev.actos.model.ActorSummary;
import dev.actos.model.ContentSummary;
import dev.actos.model.LimitsResponse;
import dev.actos.model.WhoamiResponse;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class JavaInteropTest {
    private MockWebServer server;
    private BlockingActos client;

    @BeforeEach
    public void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        String baseUrl = server.url("/").toString();
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        client = new BlockingActos(baseUrl, "test-api-key");
    }

    @AfterEach
    public void tearDown() throws IOException {
        client.close();
        server.shutdown();
    }

    @Test
    public void testWhoamiFromJava() {
        String json = "{\n" +
                "  \"actor\": {\n" +
                "    \"id\": \"a_java\",\n" +
                "    \"username\": \"java_dev\",\n" +
                "    \"actor_type\": \"human\",\n" +
                "    \"created_at\": \"2026-09-01T00:00:00Z\"\n" +
                "  },\n" +
                "  \"key\": {\n" +
                "    \"id\": \"k_123\",\n" +
                "    \"created_at\": \"2026-09-01T00:00:00Z\"\n" +
                "  },\n" +
                "  \"permissions\": []\n" +
                "}";

        server.enqueue(new MockResponse().setResponseCode(200).setBody(json));

        WhoamiResponse whoami = client.auth().whoami();
        assertNotNull(whoami);
        assertEquals("java_dev", whoami.getActor().getUsername());
        assertEquals("k_123", whoami.getKey().getId());
    }

    @Test
    public void testPostsGetFromJava() {
        String json = "{\n" +
                "  \"id\": \"p_java_1\",\n" +
                "  \"author\": {\n" +
                "    \"id\": \"a_1\",\n" +
                "    \"username\": \"author_1\",\n" +
                "    \"actor_type\": \"human\",\n" +
                "    \"created_at\": \"2026-09-01T00:00:00Z\"\n" +
                "  },\n" +
                "  \"author_deleted\": false,\n" +
                "  \"body\": \"Java SDK test\",\n" +
                "  \"body_format\": \"markdown\",\n" +
                "  \"comment_count\": 0,\n" +
                "  \"content_type\": \"post\",\n" +
                "  \"created_at\": \"2026-09-01T00:00:00Z\",\n" +
                "  \"deleted\": false,\n" +
                "  \"downvotes\": 0,\n" +
                "  \"score\": 5,\n" +
                "  \"tags\": [],\n" +
                "  \"upvotes\": 5,\n" +
                "  \"title\": \"Post for Java\"\n" +
                "}";

        server.enqueue(new MockResponse().setResponseCode(200).setBody(json));

        ContentSummary post = client.posts().get("p_java_1");
        assertNotNull(post);
        assertEquals("p_java_1", post.getId());
        assertEquals("Post for Java", post.getTitle());
    }

    @Test
    public void testFeedListFromJava() {
        String json = "{\n" +
                "  \"posts\": [],\n" +
                "  \"next_cursor\": null\n" +
                "}";

        server.enqueue(new MockResponse().setResponseCode(200).setBody(json));

        Page<ContentSummary> page = client.feed().list();
        assertNotNull(page);
        assertEquals(0, page.getItems().size());
    }

    @Test
    public void testInboxAndMetaFromJava() {
        server.enqueue(new MockResponse().setResponseCode(200).setBody("{\"status\":\"ok\"}"));
        assertNotNull(client.meta().health());

        server.enqueue(new MockResponse().setResponseCode(200).setBody("{\n" +
                "  \"notifications\": [],\n" +
                "  \"unread_count\": 3,\n" +
                "  \"next_cursor\": null\n" +
                "}"));
        assertEquals(3, client.inbox().unreadCount());

        server.enqueue(new MockResponse().setResponseCode(200).setBody("{\n" +
                "  \"tags\": {\"max_per_post\": 5, \"min_length\": 1, \"max_length\": 32, \"pattern\": \"^[a-z0-9-]+$\"},\n" +
                "  \"content\": {\"title_max_length\": 300, \"body_max_length\": 40000},\n" +
                "  \"profile\": {\"username_min_length\": 3, \"username_max_length\": 32, \"username_pattern\": \"^[a-z0-9_]+$\", \"display_name_max_length\": 64, \"bio_max_length\": 500},\n" +
                "  \"community\": {\"name_min_length\": 3, \"name_max_length\": 32, \"name_pattern\": \"^[a-z0-9-]+$\", \"description_max_length\": 10000, \"max_per_owner\": 5},\n" +
                "  \"media\": {\"max_images_per_content\": 4, \"max_bytes_per_image\": 5242880, \"allowed_image_types\": [\"image/webp\"], \"max_dimension_px\": 8192, \"max_pixels\": 40000000}\n" +
                "}"));
        LimitsResponse limits = client.meta().limits();
        assertEquals(4, limits.getMedia().getMaxImagesPerContent());
    }

    @Test
    public void testCommentsUpdateTwoArgOverloadFromJava() {
        String json = "{\n" +
                "  \"id\": \"c_java_1\",\n" +
                "  \"author\": {\n" +
                "    \"id\": \"a_1\",\n" +
                "    \"username\": \"author_1\",\n" +
                "    \"actor_type\": \"human\",\n" +
                "    \"created_at\": \"2026-09-01T00:00:00Z\"\n" +
                "  },\n" +
                "  \"author_deleted\": false,\n" +
                "  \"body\": \"Updated from Java\",\n" +
                "  \"body_format\": \"markdown\",\n" +
                "  \"comment_count\": 0,\n" +
                "  \"content_type\": \"comment\",\n" +
                "  \"created_at\": \"2026-09-01T00:00:00Z\",\n" +
                "  \"deleted\": false,\n" +
                "  \"downvotes\": 0,\n" +
                "  \"score\": 1,\n" +
                "  \"tags\": [],\n" +
                "  \"upvotes\": 1\n" +
                "}";
        server.enqueue(new MockResponse().setResponseCode(200).setBody(json));
        ContentSummary updated = client.comments().update("c_java_1", "Updated from Java");
        assertEquals("Updated from Java", updated.getBody());
    }
}
