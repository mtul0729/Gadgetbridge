package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import org.mockito.MockedConstruction;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiState;
import nodomain.freeyourgadget.gadgetbridge.model.NotificationSpec;
import nodomain.freeyourgadget.gadgetbridge.model.NotificationType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.requests.SendNotificationRemoveRequest;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.requests.SendNotificationRequest;

public class HuaweiNotificationsManagerTest {
    private HuaweiSupportProvider support;
    private HuaweiState state;
    private HuaweiNotificationsManager manager;

    @Before
    public void setUp() {
        support = mock(HuaweiSupportProvider.class);
        state = mock(HuaweiState.class);
        when(support.getDeviceState()).thenReturn(state);
        when(state.getContentLength()).thenReturn(100);
        when(state.supportsNotificationsRemoveSingle()).thenReturn(true);
        manager = new HuaweiNotificationsManager(support);
    }

    private NotificationSpec notification(final int id, final String key, final String body) {
        final NotificationSpec spec = new NotificationSpec(id);
        spec.setKey(key);
        spec.setType(NotificationType.GENERIC_SMS);
        spec.setSourceAppId("com.example.chat");
        spec.setTitle("Test");
        spec.setBody(body);
        return spec;
    }

    @Test
    public void updateRemovesPreviousNotificationBeforeSendingReplacement() throws Exception {
        final NotificationSpec previous = notification(42, "previous-key", "first");
        final NotificationSpec replacement = notification(42, "replacement-key", "second");
        final List<List<?>> removalArguments = new ArrayList<>();

        try (MockedConstruction<SendNotificationRemoveRequest> removals =
                     mockConstruction(SendNotificationRemoveRequest.class,
                             (request, context) -> removalArguments.add(context.arguments()));
             MockedConstruction<SendNotificationRequest> sends =
                     mockConstruction(SendNotificationRequest.class)) {
            manager.onNotification(previous);
            manager.onNotification(replacement);

            Assert.assertEquals(1, removals.constructed().size());
            Assert.assertEquals(2, sends.constructed().size());
            Assert.assertEquals(previous.getKey(), removalArguments.get(0).get(3));

            final InOrder order = org.mockito.Mockito.inOrder(
                    removals.constructed().get(0),
                    sends.constructed().get(1));
            order.verify(removals.constructed().get(0)).doPerform();
            order.verify(sends.constructed().get(1)).doPerform();
        }
    }

    @Test
    public void deletingUnknownNotificationDoesNotRemoveCachedNotification() {
        try (MockedConstruction<SendNotificationRequest> sends =
                     mockConstruction(SendNotificationRequest.class);
             MockedConstruction<SendNotificationRemoveRequest> removals =
                     mockConstruction(SendNotificationRemoveRequest.class)) {
            manager.onNotification(notification(42, "cached-key", "cached"));
            manager.onDeleteNotification(99);

            Assert.assertTrue(removals.constructed().isEmpty());
        }
    }

    @Test
    public void notificationReportsSourceAppForIconUpload() {
        try (MockedConstruction<SendNotificationRequest> ignored =
                     mockConstruction(SendNotificationRequest.class)) {
            manager.onNotification(notification(42, "cache-key", "message"));

            verify(support).ensureNotificationAppIcon("com.example.chat");
        }
    }

    @Test
    public void uploadedIconRefreshesLatestNotificationForThatApp() {
        final List<List<?>> removalArguments = new ArrayList<>();

        try (MockedConstruction<SendNotificationRequest> sends =
                     mockConstruction(SendNotificationRequest.class);
             MockedConstruction<SendNotificationRemoveRequest> removals =
                     mockConstruction(SendNotificationRemoveRequest.class,
                             (request, context) -> removalArguments.add(context.arguments()))) {
            manager.onNotification(notification(42, "older-key", "older"));
            manager.onNotification(notification(43, "latest-key", "latest"));

            manager.onNotificationAppIconUploaded("com.example.chat");

            Assert.assertEquals(3, sends.constructed().size());
            Assert.assertEquals(1, removals.constructed().size());
            Assert.assertEquals("latest-key", removalArguments.get(0).get(3));
        }
    }

    @Test
    public void uploadedIconDoesNotRefreshUnknownApp() {
        try (MockedConstruction<SendNotificationRequest> sends =
                     mockConstruction(SendNotificationRequest.class);
             MockedConstruction<SendNotificationRemoveRequest> removals =
                     mockConstruction(SendNotificationRemoveRequest.class)) {
            manager.onNotification(notification(42, "cache-key", "message"));

            manager.onNotificationAppIconUploaded("com.example.other");

            Assert.assertEquals(1, sends.constructed().size());
            Assert.assertTrue(removals.constructed().isEmpty());
        }
    }

    @Test
    public void uploadedIconDoesNotDuplicateNotificationWhenRemovalIsUnsupported() {
        when(state.supportsNotificationsRemoveSingle()).thenReturn(false);
        when(state.supportsNotificationsRepeatedNotify()).thenReturn(false);

        try (MockedConstruction<SendNotificationRequest> sends =
                     mockConstruction(SendNotificationRequest.class);
             MockedConstruction<SendNotificationRemoveRequest> removals =
                     mockConstruction(SendNotificationRemoveRequest.class)) {
            manager.onNotification(notification(42, "cache-key", "message"));

            manager.onNotificationAppIconUploaded("com.example.chat");

            Assert.assertEquals(1, sends.constructed().size());
            Assert.assertTrue(removals.constructed().isEmpty());
        }
    }
}
