import java.awt.Color;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Switches the running JetBrains Client to each theme named in the agent argument ("themeId=path;themeId=path"), with
 * QuickChangeLookAndFeel.switchLafAndUpdateUI, and writes that theme's table as UiColorsDump does.
 * Built and attached as UiColorsDump (docs/lux-protocol.md), with Agent-Class: ThemeDumpAll.
 *
 * The table: writes the running IDE's UIManager colors to the file named by the agent argument, as JBColor.namedColor
 * resolves them. First line: "#theme<TAB>id<TAB>name<TAB>isDark<TAB>editorSchemeId" of LafManager's current
 * theme. Then one "key<TAB>AARRGGBB" line per String key with a color, and one "*<TAB>suffix<TAB>AARRGGBB" line
 * per entry of the theme's "*" map, in that map's iteration order (JBColor.findPatternMatch takes the first).
 */
public final class ThemeDumpAll {
  public static void agentmain(final String argument) throws Exception {
    for (final String pair : argument.split(";")) {
      final String themeId = pair.substring(0, pair.indexOf('='));
      final String outputPath = pair.substring(pair.indexOf('=') + 1);
      SwingUtilities.invokeAndWait(() -> {
        try {
          final ClassLoader loader = Thread.currentThread().getContextClassLoader();
          final Class<?> lafManagerClass = Class.forName("com.intellij.ide.ui.LafManager", true, loader);
          final Object lafManager = lafManagerClass.getMethod("getInstance").invoke(null);
          final Class<?> listManager = Class.forName("com.intellij.ide.ui.laf.UiThemeProviderListManager", true, loader);
          final Object companion = listManager.getField("Companion").get(null);
          final Object manager = companion.getClass().getMethod("getInstance").invoke(companion);
          final Object info = manager.getClass().getMethod("findThemeById", String.class).invoke(manager, themeId);
          if (info == null) throw new IllegalStateException("No theme " + themeId);
          final Class<?> infoClass = Class.forName("com.intellij.ide.ui.laf.UIThemeLookAndFeelInfo", true, loader);
          Class.forName("com.intellij.ide.actions.QuickChangeLookAndFeel", true, loader)
            .getMethod("switchLafAndUpdateUI", lafManagerClass, infoClass, boolean.class)
            .invoke(null, lafManager, info, false);
        } catch (final ReflectiveOperationException switchFailure) {
          throw new IllegalStateException("Can't switch to " + themeId, switchFailure);
        }
      });
      SwingUtilities.invokeAndWait(() -> { });
      dump(outputPath);
    }
  }

  private static void dump(final String outputPath) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      try (final PrintWriter output = new PrintWriter(new FileWriter(outputPath))) {
        output.println(currentTheme());
        final Map<String, Color> colors = new TreeMap<>();
        for (final Object key : Collections.list(UIManager.getDefaults().keys())) {
          if (!(key instanceof String name) || name.equals("*")) continue;
          final Color color = UIManager.getColor(name);
          if (color != null) colors.put(name, color);
        }
        colors.forEach((name, color) -> output.println(name + "\t" + hex(color)));
        if (UIManager.get("*") instanceof Map<?, ?> wildcard) {
          for (final Map.Entry<?, ?> entry : wildcard.entrySet()) {
            if (entry.getKey() instanceof String suffix && entry.getValue() instanceof Color color) {
              output.println("*\t" + suffix + "\t" + hex(color));
            }
          }
        }
      } catch (final Exception writeFailure) {
        throw new RuntimeException(writeFailure);
      }
    });
  }

  private static String currentTheme() {
    try {
      final ClassLoader loader = Thread.currentThread().getContextClassLoader();
      final Class<?> lafManager = Class.forName("com.intellij.ide.ui.LafManager", true, loader);
      final Object theme = lafManager.getMethod("getCurrentUIThemeLookAndFeel").invoke(lafManager.getMethod("getInstance").invoke(null));
      final Class<?> info = Class.forName("com.intellij.ide.ui.laf.UIThemeLookAndFeelInfo", true, loader);
      return "#theme\t" + info.getMethod("getId").invoke(theme) + "\t" + info.getMethod("getName").invoke(theme) + "\t"
          + info.getMethod("isDark").invoke(theme) + "\t" + info.getMethod("getEditorSchemeId").invoke(theme);
    } catch (final ReflectiveOperationException lafManagerFailure) {
      throw new IllegalStateException("Can't read LafManager's current theme", lafManagerFailure);
    }
  }

  private static String hex(final Color color) {
    return String.format("%08X", color.getRGB());
  }
}
