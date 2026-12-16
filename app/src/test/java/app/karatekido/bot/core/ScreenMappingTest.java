package app.karatekido.bot.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ScreenMappingTest {

    @Test
    public void referenceSizedScreenWithDefaultsIsIdentity() {
        final ScreenMapping m = new ScreenMapping(1920, 1080, 100, 0, 0);
        assertEquals(920, m.mapX(920));
        assertEquals(994, m.mapX(994));
        assertEquals(960, m.mapX(960));
        assertEquals(623, m.mapY(623));
        assertEquals(133, m.mapY(133));
    }

    @Test
    public void portraitPhoneFitsHeightAndCentersHorizontally() {
        final ScreenMapping m = new ScreenMapping(1080, 2400, 100, 0, 0);
        assertEquals(2400 / 1080.0, m.getScale(), 1e-9);
        assertEquals(540, m.mapX(960));
        assertEquals(451, m.mapX(920));
        assertEquals(616, m.mapX(994));
        assertEquals(1384, m.mapY(623));
    }

    @Test
    public void scalePercentScalesAroundTheCenterColumnAndTop() {
        final ScreenMapping full = new ScreenMapping(1080, 2400, 100, 0, 0);
        final ScreenMapping half = new ScreenMapping(1080, 2400, 50, 0, 0);
        assertEquals(full.getScale() / 2, half.getScale(), 1e-9);
        assertEquals(540, half.mapX(960));
        assertEquals(0, half.mapY(0));
    }

    @Test
    public void offsetsAreFractionsOfTheScreenSizeSoTheyTransferBetweenResolutions() {
        final ScreenMapping a = new ScreenMapping(1000, 2000, 100, 100, -50);
        assertEquals(500 + 100, a.mapX(960));
        assertEquals(-100, a.mapY(0));
        final ScreenMapping b = new ScreenMapping(500, 1000, 100, 100, -50);
        assertEquals(250 + 50, b.mapX(960));
        assertEquals(-50, b.mapY(0));
    }
}
