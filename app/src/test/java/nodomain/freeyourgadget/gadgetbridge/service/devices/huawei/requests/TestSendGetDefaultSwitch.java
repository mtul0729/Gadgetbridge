package nodomain.freeyourgadget.gadgetbridge.service.devices.huawei.requests;

import android.content.SharedPreferences;

import org.junit.Assert;
import org.junit.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import nodomain.freeyourgadget.gadgetbridge.devices.huawei.HuaweiConstants;

public class TestSendGetDefaultSwitch {
    @Test
    public void initializesMissingTruSleepPreferenceFromDevice() {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        final SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(prefs.contains(HuaweiConstants.PREF_HUAWEI_TRUSLEEP)).thenReturn(false);
        when(prefs.edit()).thenReturn(editor);
        when(editor.putBoolean(HuaweiConstants.PREF_HUAWEI_TRUSLEEP, true)).thenReturn(editor);

        Assert.assertTrue(SendGetDefaultSwitch.initializeTruSleepDefault(prefs, true));
        verify(editor).putBoolean(HuaweiConstants.PREF_HUAWEI_TRUSLEEP, true);
        verify(editor).apply();
    }

    @Test
    public void initializesMissingTruSleepPreferenceWhenDeviceDefaultIsDisabled() {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        final SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(prefs.contains(HuaweiConstants.PREF_HUAWEI_TRUSLEEP)).thenReturn(false);
        when(prefs.edit()).thenReturn(editor);
        when(editor.putBoolean(HuaweiConstants.PREF_HUAWEI_TRUSLEEP, false)).thenReturn(editor);

        Assert.assertTrue(SendGetDefaultSwitch.initializeTruSleepDefault(prefs, false));
        verify(editor).putBoolean(HuaweiConstants.PREF_HUAWEI_TRUSLEEP, false);
        verify(editor).apply();
    }

    @Test
    public void preservesExplicitlyDisabledTruSleep() {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        when(prefs.contains(HuaweiConstants.PREF_HUAWEI_TRUSLEEP)).thenReturn(true);

        Assert.assertFalse(SendGetDefaultSwitch.initializeTruSleepDefault(prefs, true));
        verify(prefs, never()).edit();
    }

    @Test
    public void preservesExplicitlyEnabledTruSleep() {
        final SharedPreferences prefs = mock(SharedPreferences.class);
        when(prefs.contains(HuaweiConstants.PREF_HUAWEI_TRUSLEEP)).thenReturn(true);

        Assert.assertFalse(SendGetDefaultSwitch.initializeTruSleepDefault(prefs, false));
        verify(prefs, never()).edit();
    }
}
