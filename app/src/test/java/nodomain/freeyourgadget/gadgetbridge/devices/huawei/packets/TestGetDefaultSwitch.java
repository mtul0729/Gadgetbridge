package nodomain.freeyourgadget.gadgetbridge.devices.huawei.packets;

import org.junit.Assert;
import org.junit.Test;

import java.nio.ByteBuffer;

import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiCrypto;
import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiPacket;
import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiTLV;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

public class TestGetDefaultSwitch {
    private static final byte[] SECRET_KEY = new byte[16];
    private static final byte[] NONCE = new byte[16];

    private static final HuaweiPacket.ParamsProvider PARAMS_PROVIDER =
            new HuaweiPacket.ParamsProvider() {
                @Override
                public byte getDeviceSupportType() {
                    return 0;
                }

                @Override
                public byte[] getSecretKey() {
                    return SECRET_KEY;
                }

                @Override
                public byte[] getIv() {
                    return NONCE;
                }

                @Override
                public byte getEncryptMethod() {
                    return 0x01;
                }

                @Override
                public boolean areTransactionsCrypted() {
                    return true;
                }

                @Override
                public int getMtu() {
                    return 0;
                }

                @Override
                public int getSliceSize() {
                    return 0xF4;
                }
            };

    @Test
    public void decryptsAndParsesTruSleepDefaultFromBitmap()
            throws HuaweiPacket.ParseException {
        final DeviceConfig.GetDefaultSwitch.Response response =
                parseResponse(new byte[] {0x01, 0x02, 0x00, 0x0D});

        Assert.assertArrayEquals(new byte[] {0x02, 0x00, 0x0D}, response.bitmap);
        Assert.assertTrue(response.defaultTruSleepEnabled);
    }

    @Test
    public void readsBitmapAsBigEndianInteger() throws HuaweiPacket.ParseException {
        final DeviceConfig.GetDefaultSwitch.Response enabled =
                parseResponse(new byte[] {0x01, 0x00, 0x01});
        final DeviceConfig.GetDefaultSwitch.Response disabled =
                parseResponse(new byte[] {0x01, 0x01, 0x00});

        Assert.assertTrue(enabled.defaultTruSleepEnabled);
        Assert.assertFalse(disabled.defaultTruSleepEnabled);
    }

    @Test(expected = HuaweiPacket.LengthMismatchException.class)
    public void rejectsResponseWithoutBitmap() throws HuaweiPacket.ParseException {
        parseResponse(new byte[] {0x01});
    }

    @Test(expected = HuaweiPacket.InvalidPayloadException.class)
    public void rejectsUnsupportedResponseType() throws HuaweiPacket.ParseException {
        parseResponse(new byte[] {0x02, 0x00, 0x01});
    }

    private DeviceConfig.GetDefaultSwitch.Response parseResponse(byte[] plaintext)
            throws HuaweiPacket.ParseException {
        final HuaweiTLV encrypted;
        try {
            encrypted = HuaweiTLV.encryptRaw(PARAMS_PROVIDER, plaintext);
        } catch (HuaweiCrypto.CryptoException e) {
            throw new HuaweiPacket.CryptoException("Test encryption failed", e);
        }
        final byte[] encryptedTlv = encrypted.serialize();
        final byte[] payload = ByteBuffer.allocate(2 + encryptedTlv.length)
                .put(DeviceConfig.id)
                .put((byte) DeviceConfig.GetDefaultSwitch.id)
                .put(encryptedTlv)
                .array();
        final byte[] packet = buildPacket(payload);
        final HuaweiPacket parsed = new HuaweiPacket(PARAMS_PROVIDER).parse(packet);
        parsed.parseTlv();
        return (DeviceConfig.GetDefaultSwitch.Response) parsed;
    }

    private byte[] buildPacket(byte[] payload) {
        final ByteBuffer packet = ByteBuffer.allocate(payload.length + 6);
        packet.put((byte) 0x5A);
        packet.putShort((short) (payload.length + 1));
        packet.put((byte) 0x00);
        packet.put(payload);

        final byte[] withoutChecksum = java.util.Arrays.copyOf(packet.array(), packet.position());
        packet.putShort((short) CheckSums.getCRC16(withoutChecksum, 0x0000));
        return packet.array();
    }
}
