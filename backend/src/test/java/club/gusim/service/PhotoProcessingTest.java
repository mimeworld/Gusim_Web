package club.gusim.service;

import static org.junit.jupiter.api.Assertions.*;

import com.drew.lang.Rational;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PhotoProcessingTest {
    // Corners of a 3x2 source, read clockwise from the top left: A B C D.
    @ParameterizedTest
    @CsvSource({
        "1,ABCD,3", "2,BADC,3", "3,CDAB,3", "4,DCBA,3", "5,ADCB,2", "6,DABC,2", "7,CBAD,2", "8,BCDA,2"
    })
    void everyOrientationIsMadeUpright(int orientation, String corners, int width) {
        BufferedImage source = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        source.setRGB(0, 0, 'A');
        source.setRGB(2, 0, 'B');
        source.setRGB(2, 1, 'C');
        source.setRGB(0, 1, 'D');
        BufferedImage result = JpegEncoder.prepare(source, orientation, 0);
        int right = result.getWidth() - 1, bottom = result.getHeight() - 1;
        assertEquals(width, result.getWidth());
        assertEquals(5 - width, result.getHeight());
        StringBuilder found = new StringBuilder();
        for (int[] at : new int[][] {{0, 0}, {right, 0}, {right, bottom}, {0, bottom}})
            found.append((char) (result.getRGB(at[0], at[1]) & 0xFFFFFF));
        assertEquals(corners, found.toString());
    }

    @Test
    void longestEdgeIsLimitedOnlyWhenConfigured() {
        BufferedImage source = new BufferedImage(1000, 401, BufferedImage.TYPE_INT_RGB);
        assertEquals(1000, JpegEncoder.prepare(source, 1, 0).getWidth());
        assertEquals(1000, JpegEncoder.prepare(source, 1, 2000).getWidth());
        BufferedImage small = JpegEncoder.prepare(source, 6, 300);
        assertEquals(120, small.getWidth());
        assertEquals(300, small.getHeight());
    }

    @Test
    void exposureTimesUsePhotographicNotation() {
        assertEquals("1/250", ExifReader.formatExposure(new Rational(10, 2500)));
        assertEquals("1/3", ExifReader.formatExposure(new Rational(1, 3)));
        assertEquals("0.6", ExifReader.formatExposure(new Rational(6, 10)));
        assertEquals("2.5", ExifReader.formatExposure(new Rational(25, 10)));
        assertEquals("30", ExifReader.formatExposure(new Rational(30, 1)));
        assertNull(ExifReader.formatExposure(new Rational(0, 1)));
        assertNull(ExifReader.formatExposure(new Rational(1, 0)));
    }

    @Test
    void textIsCleanedAndCutToTheColumn() {
        assertEquals("Sony", ExifReader.cleanText(" Sony\0 ", 100));
        assertEquals("한글", ExifReader.cleanText("\u1112\u1161\u11ab\u1100\u1173\u11af", 100));
        assertEquals("ab", ExifReader.cleanText("abc", 2));
        assertEquals("a", ExifReader.cleanText("a\uD83D\uDE00", 2));
        assertNull(ExifReader.cleanText(" \0", 10));
    }
}
