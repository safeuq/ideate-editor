import java.awt.*;
import java.awt.font.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.Map;

public class Measure {
  public static void main(String[] arguments) {
    BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
    String[] texts = {"Build, Execution, Deployment", "Appearance & Behavior", "Search", "Cancel"};
    for (int style : new int[] {Font.PLAIN, Font.BOLD}) {
      Font font = new Font("Inter", style, 13);
      System.out.println("font " + font.getFontName() + " / " + font.getPSName() + " style " + style);
      Graphics2D graphics = image.createGraphics();
      FontMetrics metrics = graphics.getFontMetrics(font);
      System.out.println("  FontMetrics ascent " + metrics.getAscent() + " descent " + metrics.getDescent()
          + " leading " + metrics.getLeading() + " height " + metrics.getHeight());
      LineMetrics line = font.getLineMetrics("Hg", new FontRenderContext(null, true, true));
      System.out.println("  exact ascent " + line.getAscent() + " descent " + line.getDescent() + " leading " + line.getLeading());
      for (String text : texts) {
        StringBuilder out = new StringBuilder("  \"" + text + "\"");
        for (boolean fractional : new boolean[] {false, true}) {
          for (double scale : new double[] {1, 2}) {
            FontRenderContext context = new FontRenderContext(AffineTransform.getScaleInstance(scale, scale), true, fractional);
            double plain = font.getStringBounds(text, context).getWidth();
            Font kerned = font.deriveFont(Map.of(TextAttribute.KERNING, TextAttribute.KERNING_ON, TextAttribute.LIGATURES, TextAttribute.LIGATURES_ON));
            double withKerning = new TextLayout(text, kerned, context).getAdvance();
            out.append(String.format(" | fm=%s scale=%.0f: %.2f (kerned %.2f)", fractional, scale, plain, withKerning));
          }
        }
        out.append(" | stringWidth " + metrics.stringWidth(text));
        System.out.println(out);
      }
    }
  }
}
