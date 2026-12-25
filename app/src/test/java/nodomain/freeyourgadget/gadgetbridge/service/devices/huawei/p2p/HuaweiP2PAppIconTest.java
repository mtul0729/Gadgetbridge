package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.p2p;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.Bitmap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class HuaweiP2PAppIconTest {
    @Test
    public void convertImageDataHandlesWorstCaseBitmap() {
        final int width = 40;
        final int height = 40;
        final int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = 0xff000000 | i;
        }
        final Bitmap bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        final HuaweiP2PAppIcon appIcon = new HuaweiP2PAppIcon(null);

        final byte[] data = appIcon.convertImageData(bitmap);

        assertEquals(8 + pixels.length * 4, data.length);
    }
}
