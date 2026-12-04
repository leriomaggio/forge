package forge.gamemodes.net;

import forge.gamemodes.net.event.GuiGameEvent;
import io.netty.buffer.ByteBufAllocator;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.ArrayList;

public class NetworkByteTrackerShould {

    // Fails if a delta sent over the wire is not counted as one, which left the delta counters at zero
    @Test
    public void countADeltaSentThroughTheEncoder() throws Exception {
        final NetworkByteTracker tracker = new NetworkByteTracker();
        final CompatibleObjectEncoder encoder = new CompatibleObjectEncoder(tracker);
        final GuiGameEvent delta = new GuiGameEvent(ProtocolMethod.applyDelta, DeltaPacket.eventsOnly(new ArrayList<>()));
        encoder.encodeToBuf(delta, ByteBufAllocator.DEFAULT).release();
        Assert.assertEquals(tracker.getDeltaPacketCount(), 1);
        Assert.assertEquals(tracker.getDeltaBytesSent(), tracker.getTotalBytesSent());
    }
}
