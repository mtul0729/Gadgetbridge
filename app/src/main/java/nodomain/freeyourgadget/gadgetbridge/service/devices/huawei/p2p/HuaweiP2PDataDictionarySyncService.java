/*  Copyright (C) 2024 Me7c7

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p;

import androidx.annotation.NonNull;

import android.os.Handler;
import android.os.Looper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiState;
import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiPacket;
import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiTLV;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.HuaweiP2PManager;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncAltitude;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncArterialStiffness;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncBloodPressure;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncDebug;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncEmotion;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncHRV;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncInterface;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncLakeLouiseAMS;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncSkinTemperature;
import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p.dictionarysync.HuaweiDictionarySyncSleepApnea;

public class HuaweiP2PDataDictionarySyncService extends HuaweiBaseP2PService {
    private final Logger LOG = LoggerFactory.getLogger(HuaweiP2PDataDictionarySyncService.class);

    public static final String MODULE = "hw.unitedevice.datadictionarysync";

    static final long REQUEST_TIMEOUT_MS = 10_000L;
    static final int MAX_REQUEST_ATTEMPTS = 3;

    private final AtomicBoolean serviceAvailable = new AtomicBoolean(false);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object syncLock = new Object();
    private SyncSession activeSession = null;

    public interface DictionarySyncCallback {
        long onGetLastDataSyncTimestamp(int dictClass);

        void onData(int dictClass, List<HuaweiP2PDataDictionarySyncService.DictData> dictData);

        void onComplete(boolean complete);
    }

    private static class SyncSession {
        private final DictionarySyncCallback callback;
        private final List<Integer> classesToSync;
        private int currentDictClass = -1;
        private long nextRequestId = 0;
        private long pendingRequestId = 0;
        private int requestAttemptsRemaining = 0;
        private long requestStartTime = 0;
        private long requestEndTime = 0;
        private Runnable timeout = null;

        private SyncSession(DictionarySyncCallback callback, List<Integer> classesToSync) {
            this.callback = callback;
            this.classesToSync = classesToSync;
        }
    }

    public HuaweiP2PDataDictionarySyncService(HuaweiP2PManager manager) {
        super(manager);
        LOG.info("P2PDataDictionarySyncService");
    }

    @Override
    public String getModule() {
        return HuaweiP2PDataDictionarySyncService.MODULE;
    }

    @Override
    public String getPackage() {
        return "hw.watch.health.filesync";
    }

    @Override
    public String getFingerprint() {
        return "SystemApp";
    }

    // According to HCI logs this value is variable size.
    public static byte[] dictToBytes(int value) {
        if (value < 256) {
            return new byte[]{(byte) value};
        }

        int numBytes = 0;
        int temp = value;
        while (temp > 0) {
            temp >>= 8;
            numBytes++;
        }

        byte[] byteArray = new byte[numBytes];
        for (int j = numBytes - 1; j >= 0; j--) {
            byteArray[j] = (byte) (value & 0xFF);
            value >>= 8;
        }
        return byteArray;
    }

    private List<HuaweiDictionarySyncInterface> getSyncHandlers() {
        List<HuaweiDictionarySyncInterface> ret = new ArrayList<>();
        ret.add(new HuaweiDictionarySyncSkinTemperature());
        ret.add(new HuaweiDictionarySyncHRV());
        ret.add(new HuaweiDictionarySyncEmotion());
        ret.add(new HuaweiDictionarySyncSleepApnea());
        ret.add(new HuaweiDictionarySyncArterialStiffness());
        ret.add(new HuaweiDictionarySyncAltitude());
        ret.add(new HuaweiDictionarySyncBloodPressure());
        ret.add(new HuaweiDictionarySyncLakeLouiseAMS());
        ret.add(new HuaweiDictionarySyncDebug());
        return ret;
    }

    public Map<Integer, HuaweiDictionarySyncInterface> getAllSupported(HuaweiState state) {
        List<HuaweiDictionarySyncInterface> handlers = getSyncHandlers();
        Map<Integer, HuaweiDictionarySyncInterface> ret = new HashMap<>();
        for(HuaweiDictionarySyncInterface i: handlers) {
            if(i.supports(state)) {
                ret.put(i.getDataClass(), i);
            }
        }
        return ret;
    }

    public void startSync(List<Integer> dictClasses, DictionarySyncCallback callback) {
        LOG.info("P2PDataDictionarySyncService startSync {}", dictClasses);
        if (callback == null) {
            LOG.error("P2PDataDictionarySyncService  startSync callback is null");
            return;
        }
        if (dictClasses == null || dictClasses.isEmpty()) {
            callback.onComplete(false);
            return;
        }

        final SyncSession session = new SyncSession(callback, new ArrayList<>(dictClasses));
        boolean alreadyRunning = false;
        synchronized (syncLock) {
            if (activeSession != null) {
                LOG.info("P2PDataDictionarySyncService sync already in progress");
                alreadyRunning = true;
            } else {
                activeSession = session;
            }
        }
        if (alreadyRunning) {
            callback.onComplete(false);
            return;
        }
        sendNextRequest(session);
    }

    private void sendNextRequest(SyncSession session) {
        int dictClass = -1;
        boolean complete = false;
        synchronized (syncLock) {
            if (activeSession != session || session.currentDictClass != -1) {
                return;
            }
            if (session.classesToSync.isEmpty()) {
                complete = true;
            } else {
                dictClass = session.classesToSync.remove(0);
                session.currentDictClass = dictClass;
            }
        }
        if (complete) {
            finishSession(session, true);
            return;
        }
        prepareSyncRequest(session, dictClass);
    }

    private void prepareSyncRequest(SyncSession session, int dictClass) {
        LOG.info("P2PDataDictionarySyncService class {}", dictClass);
        synchronized (syncLock) {
            if (activeSession != session || session.currentDictClass != dictClass) {
                return;
            }
        }

        if (!serviceAvailable.get()) {
            LOG.info("P2PDataDictionarySyncService not available");
            finishSession(session, false);
            return;
        }

        long startTime;
        try {
            startTime = session.callback.onGetLastDataSyncTimestamp(dictClass);
        } catch (RuntimeException e) {
            LOG.error("P2PDataDictionarySyncService failed to get last sync timestamp", e);
            finishSession(session, false);
            return;
        }
        if (startTime < 0) {
            LOG.info("P2PDataDictionarySyncService start time is less then 0");
            finishSession(session, false);
            return;
        }

        prepareSyncRequest(session, dictClass, startTime);
    }

    private void prepareSyncRequest(SyncSession session, int dictClass, long startTime) {
        if (startTime > 0) {
            startTime += 1000;
        }
        synchronized (syncLock) {
            if (activeSession != session || session.currentDictClass != dictClass) {
                return;
            }
            session.requestStartTime = startTime;
            session.requestEndTime = System.currentTimeMillis();
            session.requestAttemptsRemaining = MAX_REQUEST_ATTEMPTS;
        }
        sendSyncRequest(session, dictClass);
    }

    private void sendSyncRequest(SyncSession session, int dictClass) {
        final long startTime;
        final long endTime;
        synchronized (syncLock) {
            if (activeSession != session || session.currentDictClass != dictClass ||
                    session.requestAttemptsRemaining <= 0) {
                return;
            }
            startTime = session.requestStartTime;
            endTime = session.requestEndTime;
        }

        HuaweiTLV tlv = new HuaweiTLV()
                .put(0x1, (byte) 1)
                .put(0x2, dictToBytes(dictClass))
                .put(0x5, startTime)
                .put(0x6, endTime)
                .put(0x0d, (byte) 1);
        byte[] data = tlv.serialize();
        if (data == null) {
            LOG.error("Incorrect data");
            finishSession(session, false);
            return;
        }

        ByteBuffer packet = ByteBuffer.allocate(1 + data.length);
        packet.put((byte) 0x1); // type tlv
        packet.put(data);
        packet.flip();

        final long requestId;
        synchronized (syncLock) {
            if (activeSession != session || session.currentDictClass != dictClass) {
                return;
            }
            requestId = ++session.nextRequestId;
            session.pendingRequestId = requestId;
            session.timeout = () -> handleRequestTimeout(session, requestId);
            handler.postDelayed(session.timeout, REQUEST_TIMEOUT_MS);
        }

        LOG.info("P2PDataDictionarySyncService send command");
        if (!sendCommand(packet.array(), null)) {
            LOG.warn("P2PDataDictionarySyncService send failed, waiting for retry");
        }
    }

    private void handleRequestTimeout(SyncSession session, long requestId) {
        synchronized (syncLock) {
            if (activeSession != session || session.pendingRequestId != requestId) {
                return;
            }
            cancelTimeoutLocked(session);
            session.pendingRequestId = 0;
            session.requestAttemptsRemaining--;
        }

        if (session.requestAttemptsRemaining > 0) {
            LOG.warn("P2PDataDictionarySyncService request timed out, retrying {}", session.currentDictClass);
            sendSyncRequest(session, session.currentDictClass);
        } else {
            failSession(session, "request timed out");
        }
    }

    private void failSession(SyncSession session, String reason) {
        final DictionarySyncCallback callback;
        synchronized (syncLock) {
            if (activeSession != session) {
                return;
            }
            activeSession = null;
            cancelTimeoutLocked(session);
            session.currentDictClass = -1;
            session.pendingRequestId = 0;
            session.requestAttemptsRemaining = 0;
            session.classesToSync.clear();
            callback = session.callback;
        }
        LOG.error("P2PDataDictionarySyncService {}", reason);
        callback.onComplete(false);
    }

    private void finishSession(SyncSession session, boolean complete) {
        final DictionarySyncCallback callback;
        synchronized (syncLock) {
            if (activeSession != session) {
                return;
            }
            activeSession = null;
            cancelTimeoutLocked(session);
            session.currentDictClass = -1;
            session.pendingRequestId = 0;
            session.requestAttemptsRemaining = 0;
            session.classesToSync.clear();
            callback = session.callback;
        }
        callback.onComplete(complete);
    }

    private void cancelTimeoutLocked(SyncSession session) {
        if (session.timeout != null) {
            handler.removeCallbacks(session.timeout);
            session.timeout = null;
        }
    }

    private void clearCurrentClass(SyncSession session, int dictClass) {
        synchronized (syncLock) {
            if (activeSession == session && session.currentDictClass == dictClass) {
                session.currentDictClass = -1;
            }
        }
    }

    @Override
    public void registered() {
        serviceAvailable.set(false);
        sendPing((code, data) -> {
            if ((byte) code != (byte) 0xca)
                return;
            serviceAvailable.set(true);
        });
    }

    @Override
    public void unregister() {
        serviceAvailable.set(false);
        final DictionarySyncCallback callback;
        synchronized (syncLock) {
            if (activeSession == null) {
                return;
            }
            callback = activeSession.callback;
            cancelTimeoutLocked(activeSession);
            activeSession.currentDictClass = -1;
            activeSession.pendingRequestId = 0;
            activeSession.requestAttemptsRemaining = 0;
            activeSession.classesToSync.clear();
            activeSession = null;
        }
        callback.onComplete(false);
    }

    public static class DictData {
        public static class DictDataValue {
            private final int dataType;
            private final byte tag;
            private final byte[] value;

            public DictDataValue(int dataType, byte tag, byte[] value) {
                this.dataType = dataType;
                this.tag = tag;
                this.value = value;
            }

            public int getDataType() {
                return dataType;
            }

            public byte getTag() {
                return tag;
            }

            public byte[] getValue() {
                return value;
            }

            @NonNull
            @Override
            public String toString() {
                final StringBuilder sb = new StringBuilder("HuaweiDictDataValue{");
                sb.append("dataType=").append(dataType);
                sb.append(", tag=").append(tag);
                sb.append(", value=");
                if (value == null) sb.append("null");
                else {
                    sb.append('[');
                    for (int i = 0; i < value.length; ++i)
                        sb.append(i == 0 ? "" : ", ").append(value[i]);
                    sb.append(']');
                }
                sb.append('}');
                return sb.toString();
            }
        }


        private final int dictClass;
        private final long startTimestamp;
        private final long endTimestamp;
        private final long modifyTimestamp;
        private final List<DictDataValue> data;

        public DictData(int dictClass, long startTimestamp, long endTimestamp, long modifyTimestamp, List<DictDataValue> data) {
            this.dictClass = dictClass;
            this.startTimestamp = startTimestamp;
            this.endTimestamp = endTimestamp;
            this.modifyTimestamp = modifyTimestamp;
            this.data = data;
        }

        public int getDictClass() {
            return dictClass;
        }

        public long getStartTimestamp() {
            return startTimestamp;
        }

        public long getEndTimestamp() {
            return endTimestamp;
        }

        public long getModifyTimestamp() {
            return modifyTimestamp;
        }

        public List<DictDataValue> getData() {
            return data;
        }

        @NonNull
        @Override
        public String toString() {
            return "HuaweiDictSample{" + "startTime=" + startTimestamp +
                    ", endTime=" + endTimestamp +
                    ", modifyTime=" + modifyTimestamp +
                    ", data=" + data +
                    '}';
        }
    }

    @Override
    public void handleData(byte[] data) {
        LOG.info("P2PDataDictionarySyncService handleData: {}", data == null ? "null" : data.length);
        if (data == null || data.length == 0) {
            failActiveSession("empty response");
            return;
        }
        if (data[0] != 1) {
            LOG.info("P2PDataDictionarySyncService unsupported data: {}", data[0]);
            failActiveSession("unsupported response type");
            return;
        }

        final SyncSession session;
        synchronized (syncLock) {
            session = activeSession;
            if (session == null) {
                return;
            }
        }
        try {
            HuaweiTLV tlv = new HuaweiTLV();
            tlv.parse(data, 1, data.length - 1);

            int operation = tlv.getInteger(0x01);
            int dictClass = tlv.getInteger(0x02);

            synchronized (syncLock) {
                if (activeSession != session || session.currentDictClass != dictClass || session.pendingRequestId == 0) {
                    LOG.info("P2PDataDictionarySyncService ignoring response for class {}", dictClass);
                    return;
                }
                cancelTimeoutLocked(session);
                session.pendingRequestId = 0;
            }

            if (operation != 1) {
                LOG.info("P2PDataDictionarySyncService unknown operation: {}", operation);
                finishSession(session, false);
                return;
            }

            //NOTE: all tags with high bit set should be parsed as container

            List<DictData> result = new ArrayList<>();

            long lastTimestamp = 0;

            for (HuaweiTLV blockTlv : tlv.getObjects(0x83)) {
                for (HuaweiTLV l : blockTlv.getObjects(0x84)) {
                    //5 - start time, 6 - end time, 0xc - modify time
                    long startTimestamp = l.getLong(0x5);
                    long endTimestamp = 0;
                    long modifyTimestamp = 0;
                    if (l.contains(0x6))
                        endTimestamp = l.getLong(0x6);
                    if (l.contains(0xc))
                        modifyTimestamp = l.getLong(0xc);
                    List<DictData.DictDataValue> dataValues = new ArrayList<>();
                    for (HuaweiTLV l1 : l.getObjects(0x87)) {
                        for (HuaweiTLV ll : l1.getObjects(0x88)) {
                            int type = ll.getInteger(0x9);
                            if (ll.contains(0xa))
                                dataValues.add(new DictData.DictDataValue(type, (byte) 0xa, ll.getBytes(0xa)));
                            if (ll.contains(0xb))
                                dataValues.add(new DictData.DictDataValue(type, (byte) 0xb, ll.getBytes(0xb)));
                        }
                    }
                    result.add(new DictData(dictClass, startTimestamp, endTimestamp, modifyTimestamp, dataValues));
                    lastTimestamp = Math.max(lastTimestamp, Math.max(endTimestamp, modifyTimestamp));
                }
            }

            synchronized (syncLock) {
                if (activeSession != session) {
                    return;
                }
            }
            try {
                session.callback.onData(dictClass, result);
            } catch (RuntimeException e) {
                LOG.error("P2PDataDictionarySyncService data callback failed", e);
                finishSession(session, false);
                return;
            }

            if (!result.isEmpty()) {
                prepareSyncRequest(session, dictClass, lastTimestamp);
            } else {
                clearCurrentClass(session, dictClass);
                sendNextRequest(session);
            }
        } catch (HuaweiPacket.MissingTagException | RuntimeException e) {
            LOG.error("P2PDataDictionarySyncService parse error", e);
            finishSession(session, false);
        }
    }

    private void failActiveSession(String reason) {
        final DictionarySyncCallback callback;
        synchronized (syncLock) {
            if (activeSession == null) {
                return;
            }
            callback = activeSession.callback;
            cancelTimeoutLocked(activeSession);
            activeSession.currentDictClass = -1;
            activeSession.pendingRequestId = 0;
            activeSession.classesToSync.clear();
            activeSession = null;
        }
        LOG.error("P2PDataDictionarySyncService {}", reason);
        callback.onComplete(false);
    }

    public static HuaweiP2PDataDictionarySyncService getRegisteredInstance(HuaweiP2PManager manager) {
        return (HuaweiP2PDataDictionarySyncService) manager.getRegisteredService(HuaweiP2PDataDictionarySyncService.MODULE);
    }

}
