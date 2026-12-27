package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiTLV;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class HuaweiP2PDataDictionarySyncServiceTest {
    private static final int SLEEP_CLASS = 500002;
    private static final int HRV_CLASS = 500031;

    private static class TestService extends HuaweiP2PDataDictionarySyncService {
        private boolean sendResult = true;
        private final List<byte[]> sentPackets = new ArrayList<>();

        private TestService() {
            super(null);
        }

        @Override
        public void registered() {
            super.registered();
        }

        @Override
        public void sendPing(HuaweiP2PCallback callback) {
            callback.onResponse(0xca, new byte[0]);
        }

        @Override
        public boolean sendCommand(byte[] sendData, HuaweiP2PCallback callback) {
            sentPackets.add(sendData);
            return sendResult;
        }
    }

    private static class RecordingCallback implements HuaweiP2PDataDictionarySyncService.DictionarySyncCallback {
        private final List<Integer> requestedClasses = new ArrayList<>();
        private final List<Boolean> completions = new ArrayList<>();

        @Override
        public long onGetLastDataSyncTimestamp(int dictClass) {
            requestedClasses.add(dictClass);
            return 0;
        }

        @Override
        public void onData(int dictClass, List<HuaweiP2PDataDictionarySyncService.DictData> dictData) {
        }

        @Override
        public void onComplete(boolean complete) {
            completions.add(complete);
        }
    }

    private static TestService readyService() {
        final TestService service = new TestService();
        service.registered();
        return service;
    }

    private static byte[] response(int operation, int dictClass) {
        final byte[] tlv = new HuaweiTLV()
                .put(0x01, operation)
                .put(0x02, dictClass)
                .serialize();
        return ByteBuffer.allocate(1 + tlv.length)
                .put((byte) 0x01)
                .put(tlv)
                .array();
    }

    @Test
    public void requestTimeoutRetriesSameQueryBeforeFailing() {
        final TestService service = readyService();
        final RecordingCallback callback = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), callback);

        assertEquals(1, service.sentPackets.size());
        final byte[] firstRequest = service.sentPackets.get(0);
        assertTrue(callback.completions.isEmpty());

        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));

        assertEquals(2, service.sentPackets.size());
        assertTrue(Arrays.equals(firstRequest, service.sentPackets.get(1)));
        assertTrue(callback.completions.isEmpty());

        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));

        assertEquals(3, service.sentPackets.size());
        assertTrue(Arrays.equals(firstRequest, service.sentPackets.get(2)));
        assertTrue(callback.completions.isEmpty());

        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));

        assertEquals(Collections.singletonList(false), callback.completions);
    }

    @Test
    public void lateResponseIsAcceptedDuringRetry() {
        final TestService service = readyService();
        final RecordingCallback callback = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), callback);

        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));
        service.handleData(response(1, SLEEP_CLASS));

        assertEquals(Collections.singletonList(true), callback.completions);
    }

    @Test
    public void responseCancelsTimeout() {
        final TestService service = readyService();
        final RecordingCallback callback = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), callback);

        service.handleData(response(1, SLEEP_CLASS));
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));

        assertEquals(Collections.singletonList(true), callback.completions);
    }

    @Test
    public void unknownOperationFailsAndAllowsRetry() {
        final TestService service = readyService();
        final RecordingCallback first = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), first);

        service.handleData(response(2, SLEEP_CLASS));

        assertEquals(Collections.singletonList(false), first.completions);

        final RecordingCallback retry = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), retry);
        service.handleData(response(1, SLEEP_CLASS));

        assertEquals(Collections.singletonList(true), retry.completions);
    }

    @Test
    public void malformedResponseFailsAndAllowsRetry() {
        final TestService service = readyService();
        final RecordingCallback first = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), first);

        service.handleData(new byte[]{0x01});

        assertEquals(Collections.singletonList(false), first.completions);

        final RecordingCallback retry = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), retry);
        service.handleData(response(1, SLEEP_CLASS));

        assertEquals(Collections.singletonList(true), retry.completions);
    }

    @Test
    public void sendFailureWaitsForRetry() {
        final TestService service = readyService();
        service.sendResult = false;
        final RecordingCallback callback = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), callback);

        assertTrue(callback.completions.isEmpty());

        service.sendResult = true;
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));
        service.handleData(response(1, SLEEP_CLASS));

        assertEquals(2, service.sentPackets.size());
        assertEquals(Collections.singletonList(true), callback.completions);
    }

    @Test
    public void unregisterFailsActiveSyncOnlyOnce() {
        final TestService service = readyService();
        final RecordingCallback callback = new RecordingCallback();
        service.startSync(Collections.singletonList(SLEEP_CLASS), callback);

        service.unregister();
        service.handleData(response(1, SLEEP_CLASS));
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(
                HuaweiP2PDataDictionarySyncService.REQUEST_TIMEOUT_MS));

        assertEquals(Collections.singletonList(false), callback.completions);
    }

    @Test
    public void sequentialClassesAdvanceAfterEmptyResponse() {
        final TestService service = readyService();
        final RecordingCallback callback = new RecordingCallback();
        service.startSync(Arrays.asList(SLEEP_CLASS, HRV_CLASS), callback);

        service.handleData(response(1, SLEEP_CLASS));

        assertEquals(Arrays.asList(SLEEP_CLASS, HRV_CLASS), callback.requestedClasses);
        assertTrue(callback.completions.isEmpty());

        service.handleData(response(1, HRV_CLASS));

        assertEquals(Collections.singletonList(true), callback.completions);
    }
}
