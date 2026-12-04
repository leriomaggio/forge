package forge.gamemodes.net;

import org.testng.Assert;
import org.testng.annotations.Test;

public class ReplyPoolShould {

    // Fails if a wait that starts after a disconnect cancelled the pool throws instead of returning no reply
    @Test(timeOut = 5_000)
    public void returnNoReplyWhenCancelledBeforeTheWait() {
        final ReplyPool pool = new ReplyPool();
        pool.initialize(1);
        pool.cancelAll();
        Assert.assertNull(pool.get(1));
    }
}
