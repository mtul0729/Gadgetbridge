package nodomain.freeyourgadget.gadgetbridge.devices.huawei;

import org.junit.Assert;
import org.junit.Test;

import java.util.List;

public class TestHuaweiTrueSleepSequenceDataParser {
    @Test
    public void decodesValidDataAsFloat() {
        final HuaweiTrueSleepSequenceDataParser.SleepSummary summary =
                new HuaweiTrueSleepSequenceDataParser.SleepSummary();
        summary.sleepScore = 81;

        new HuaweiTrueSleepSequenceDataParser().fillData(
                summary,
                700013786,
                1,
                new byte[] {0x3f, 0x54, (byte) 0xa2, (byte) 0xce}
        );

        Assert.assertEquals(0.8306f, summary.validData, 0.0001f);
        HuaweiTrueSleepSequenceDataParser.correctSummary(summary);
        Assert.assertEquals(0.8306f, summary.validData, 0.0001f);
        Assert.assertEquals(81, summary.sleepScore);
        Assert.assertEquals(
                1_798_143_120L,
                HuaweiTrueSleepSequenceDataParser.getTime(
                        1_798_144_080L,
                        1_798_143_120L,
                        summary.validData,
                        true
                )
        );
    }

    @Test
    public void preservesInvalidValidDataSentinel() {
        final HuaweiTrueSleepSequenceDataParser.SleepSummary summary =
                new HuaweiTrueSleepSequenceDataParser.SleepSummary();
        summary.sleepScore = 81;

        new HuaweiTrueSleepSequenceDataParser().fillData(
                summary,
                700013786,
                1,
                new byte[] {(byte) 0xbf, (byte) 0x80, 0x00, 0x00}
        );
        HuaweiTrueSleepSequenceDataParser.correctSummary(summary);

        Assert.assertEquals(-1.0f, summary.validData, 0.0f);
        Assert.assertEquals(-1, summary.sleepScore);
    }

    @Test
    public void parsesRecordedNapStages() {
        final List<HuaweiTrueSleepSequenceDataParser.SleepStage> stages =
                HuaweiTrueSleepSequenceDataParser.parseSleepDetails(
                        new byte[] {116, 19, 0, 0, 5, 0, 0, 0},
                        1_798_110_840L
                );

        Assert.assertNotNull(stages);
        Assert.assertEquals(83, stages.size());
        Assert.assertEquals(1_798_110_840L, stages.get(0).getTime());
        Assert.assertEquals(5, stages.get(0).getStage());
        Assert.assertEquals(1_798_115_760L, stages.get(82).getTime());
        Assert.assertEquals(5, stages.get(82).getStage());
    }

    @Test
    public void ignoresIncompleteStageRecord() {
        final List<HuaweiTrueSleepSequenceDataParser.SleepStage> stages =
                HuaweiTrueSleepSequenceDataParser.parseSleepDetails(
                        new byte[] {1, 2, 3, 4},
                        1_798_110_840L
                );

        Assert.assertNotNull(stages);
        Assert.assertTrue(stages.isEmpty());
    }
}
