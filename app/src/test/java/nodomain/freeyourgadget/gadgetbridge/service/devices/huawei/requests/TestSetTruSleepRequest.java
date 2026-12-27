package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.requests;

import android.content.SharedPreferences;

import org.junit.Assert;
import org.junit.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiConstants;

public class TestSetTruSleepRequest {
    @Test
    public void sendsConfiguredTruSleepPreference() {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        when(prefs.contains(HuaweiConstants.PREF_HUAWEI_TRUSLEEP)).thenReturn(true);

        Assert.assertTrue(SetTruSleepRequest.hasTruSleepPreference(prefs));
    }

    @Test
    public void skipsUninitializedTruSleepPreference() {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        when(prefs.contains(HuaweiConstants.PREF_HUAWEI_TRUSLEEP)).thenReturn(false);

        Assert.assertFalse(SetTruSleepRequest.hasTruSleepPreference(prefs));
    }
}
