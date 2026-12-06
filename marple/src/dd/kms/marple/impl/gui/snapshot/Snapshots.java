package dd.kms.marple.impl.gui.snapshot;

import com.google.common.base.Strings;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileFilter;
import java.awt.*;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Takes snapshots of components, windows, images, icons, and paints. All {@code takeSnapshot} methods check the size of
 * the snapshot right before the image is allocated and throw a {@link SnapshotException} if it is not positive or if it
 * exceeds {@code maxPixels}. This protects against {@link OutOfMemoryError}s for huge targets, e.g., a table with many
 * rows inside a scroll pane.
 */
public class Snapshots
{
	/**
	 * Default for the maximum number of pixels of a snapshot (about 160 MB). It is used for the snapshots taken by
	 * the user and by the AI agent.
	 */
	public static final long	DEFAULT_MAX_PIXELS	= 40_000_000L;

	public static final List<ExtensionFileFilter> IMAGE_FILE_FILTERS	= Arrays.stream(ImageIO.getWriterFileSuffixes())
		.map(String::toLowerCase)
		.distinct()
		.sorted()
		.map(ExtensionFileFilter::new)
		.collect(Collectors.toList());

	/*
	 * Adapted from Screen Image by Rob Camick (https://tips4java.wordpress.com/2008/10/13/screen-image/)
	 */
	public static BufferedImage takeSnapshot(JComponent component, long maxPixels) {
		if (!component.isDisplayable()) {
			Dimension size = component.getSize();
			if (size.width == 0 || size.height == 0) {
				component.setSize(component.getPreferredSize());
			}
			layoutComponent( component );
		}

		return paintOffscreen(component, !component.isOpaque(), component::print, maxPixels);
	}

	/**
	 * Takes a snapshot of the content of the window including its menu bar. The window decorations (title bar,
	 * border) are not included because they are painted by the operating system. Like for components, the
	 * window is painted offscreen, so it does not matter whether it is visible or covered by other windows.
	 */
	public static BufferedImage takeSnapshot(Window window, long maxPixels) {
		if (window instanceof RootPaneContainer) {
			JRootPane rootPane = ((RootPaneContainer) window).getRootPane();
			Dimension windowSize = window.getSize();
			if (!window.isDisplayable() && rootPane.getWidth() == 0 && rootPane.getHeight() == 0 && windowSize.width > 0 && windowSize.height > 0) {
				// the window has never been shown, so its content has not been laid out: use the size of the window instead of the preferred size
				rootPane.setSize(windowSize);
			}
			return takeSnapshot(rootPane, maxPixels);
		}
		// AWT window
		return paintOffscreen(window, true, window::printAll, maxPixels);
	}

	/**
	 * Creates an image with the size of the component and lets {@code painter} paint the component into it.
	 * If {@code fillBackground} is set, the image is filled with the component's background first.
	 */
	private static BufferedImage paintOffscreen(Component component, boolean fillBackground, Consumer<Graphics2D> painter, long maxPixels) {
		Dimension size = component.getSize();
		BufferedImage screenshot = createImage(size.width, size.height, BufferedImage.TYPE_INT_RGB, maxPixels);
		Graphics2D g = screenshot.createGraphics();
		try {
			if (fillBackground) {
				Color background = component.getBackground();
				g.setColor(background != null ? background : Color.WHITE);
				g.fillRect(0, 0, size.width, size.height);
			}
			painter.accept(g);
		} finally {
			g.dispose();
		}
		return screenshot;
	}

	private static void layoutComponent(Component component) {
		synchronized (component.getTreeLock()) {
			component.doLayout();
			if (component instanceof Container) {
				Container container = (Container) component;
				for (Component child : container.getComponents()) {
					layoutComponent(child);
				}
			}
		}
	}

	/**
	 * Creates the image for a snapshot after checking its size. This is the only place where images for snapshots are
	 * allocated.
	 *
	 * @throws SnapshotException if the size is not positive or exceeds {@code maxPixels}
	 */
	private static BufferedImage createImage(int width, int height, int imageType, long maxPixels) {
		if (width <= 0 || height <= 0) {
			throw new SnapshotException(false, "Cannot take a snapshot: the size is " + width + "x" + height);
		}
		if ((long) width * height > maxPixels) {
			throw new SnapshotException(true, "Cannot take a snapshot: the size " + width + "x" + height
				+ " exceeds the maximum of " + maxPixels + " pixels");
		}
		return new BufferedImage(width, height, imageType);
	}

	/**
	 * @throws SnapshotException if the size of the image is not known yet (e.g., because it is still being loaded) or
	 *                           exceeds {@code maxPixels}
	 */
	public static BufferedImage takeSnapshot(Image image, long maxPixels) {
		BufferedImage bufferedImage = createImage(image.getWidth(null), image.getHeight(null), BufferedImage.TYPE_INT_ARGB, maxPixels);
		Graphics2D graphics = bufferedImage.createGraphics();
		graphics.drawImage(image, 0, 0, null);
		graphics.dispose();
		return bufferedImage;
	}

	public static BufferedImage takeSnapshot(Icon icon, long maxPixels) {
		BufferedImage bufferedImage = createImage(icon.getIconWidth(), icon.getIconHeight(), BufferedImage.TYPE_INT_ARGB, maxPixels);
		try {
			icon.paintIcon(null, bufferedImage.getGraphics(), 0, 0);
		} catch (Exception ignored) {
			// occurs for some icons; currently, we just do not paint them
		}
		return bufferedImage;
	}

	public static BufferedImage takeSnapshot(Paint paint, int width, int height, long maxPixels) {
		BufferedImage bufferedImage = createImage(width, height, BufferedImage.TYPE_INT_ARGB, maxPixels);
		Graphics2D graphics = bufferedImage.createGraphics();
		graphics.setPaint(paint);
		graphics.fillRect(0, 0, width, height);
		graphics.dispose();
		return bufferedImage;
	}

	public static void copyToClipboard(Image screenshot) {
		TransferableImage transferableImage = new TransferableImage(screenshot);
		Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
		clipboard.setContents(transferableImage, null);
	}

	public static void save(BufferedImage screenshot, File file, JComponent parent) {
		String extension = Strings.nullToEmpty(getExtension(file));
		if (!isSupportedImageFile(file)) {
			showExportError("The image extension '" + extension + "' is not supported.", parent);
			return;
		}
		if (file.exists() && !file.isFile()) {
			showExportError("The specified target is no file.", parent);
			return;
		}
		if (file.exists()) {
			int userDecision = JOptionPane.showConfirmDialog(parent,
				"The specified file does already exist. Overwrite?",
				"Image Export",
				JOptionPane.YES_NO_OPTION,
				JOptionPane.QUESTION_MESSAGE
			);
			if (userDecision != JOptionPane.YES_OPTION) {
				return;
			}
		}
		try {
			ImageIO.write(screenshot, extension, file);
		} catch (IOException e) {
			JOptionPane.showMessageDialog(parent, "Exception when saving file: " + e.getClass().getSimpleName() + "(" + e.getMessage() + ")");
		}
	}

	public static boolean isSupportedImageFile(File file) {
		return file != null && IMAGE_FILE_FILTERS.stream().anyMatch(filter -> filter.accept(file));
	}

	public static String getExtension(File file) {
		if (file == null) {
			return null;
		}
		String fileName = file.getName();
		int dotPosition = fileName.lastIndexOf('.');
		return dotPosition < 0 ? null : fileName.substring(dotPosition + 1);
	}

	public static String getExtension(FileFilter fileFilter) {
		return fileFilter instanceof ExtensionFileFilter
			? ((ExtensionFileFilter) fileFilter).getExtension()
			: null;
	}

	public static FileFilter getFileFilter(String extension) {
		return IMAGE_FILE_FILTERS.stream().filter(filter -> filter.getExtension().equalsIgnoreCase(extension)).findFirst().orElse(null);
	}

	private static void showExportError(String message, JComponent parent) {
		JOptionPane.showMessageDialog(parent, message, "Export Error", JOptionPane.ERROR_MESSAGE);
	}

	private static class TransferableImage implements Transferable
	{
		private final Image	image;

		private TransferableImage(Image image) {
			this.image = image;
		}

		@Override
		public DataFlavor[] getTransferDataFlavors() {
			return new DataFlavor[]{ DataFlavor.imageFlavor };
		}

		@Override
		public boolean isDataFlavorSupported(DataFlavor flavor) {
			return DataFlavor.imageFlavor.equals(flavor);
		}

		@Override
		public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
			if (isDataFlavorSupported(flavor) && image != null) {
				return image;
			}
			throw new UnsupportedFlavorException(flavor);
		}
	}

	private static class ExtensionFileFilter extends FileFilter
	{
		private final String	extension;

		private ExtensionFileFilter(String extension) {
			this.extension = extension;
		}

		@Override
		public boolean accept(File file) {
			return file != null
				&& (file.isDirectory() || extension.equalsIgnoreCase(Snapshots.getExtension(file)));
		}

		@Override
		public String getDescription() {
			return extension + " image (*." + extension + ")";
		}

		String getExtension() {
			return extension;
		}
	}
}
