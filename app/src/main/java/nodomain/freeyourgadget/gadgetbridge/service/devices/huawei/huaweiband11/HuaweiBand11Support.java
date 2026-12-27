package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.huaweiband11;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.HuaweiLESupport;

public class HuaweiBand11Support extends HuaweiLESupport {
    private static final Logger LOG = LoggerFactory.getLogger(HuaweiBand11Support.class);

    @SuppressLint("MissingPermission")
    @Override
    public boolean connect() {
        final BluetoothDevice device = getBluetoothAdapter().getRemoteDevice(getDevice().getAddress());
        if (device.getBondState() == BluetoothDevice.BOND_NONE) {
            try {
                BluetoothDevice.class.getMethod("createBond", int.class)
                        .invoke(device, BluetoothDevice.TRANSPORT_LE);
            } catch (ReflectiveOperationException e) {
                LOG.warn("Failed to create LE bond for Band 11", e);
            }
        }
        return super.connect();
    }
}
