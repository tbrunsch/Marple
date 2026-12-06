package dd.kms.marple.api.aiagent.backend;

import dd.kms.zenodot.api.common.Nullable;

public final class AiToolResult
{
	public static AiToolResult success(String text) {
		return new AiToolResult(text, false, null, null);
	}

	/**
	 * A successful result that contains an image in addition to the text, e.g., a snapshot of a component.
	 * The agent receives the image as image, not as text, so the model can see it.
	 *
	 * @param text				describes the image (e.g., its size); may be empty
	 * @param imageData			the encoded image; it is copied
	 * @param imageMimeType		the MIME type of the encoding, e.g., {@code "image/png"}
	 */
	public static AiToolResult successWithImage(String text, byte[] imageData, String imageMimeType) {
		return new AiToolResult(text, false, imageData.clone(), imageMimeType);
	}

	public static AiToolResult error(String text) {
		return new AiToolResult(text, true, null, null);
	}

	private final String	text;
	private final boolean	error;
	@Nullable
	private final byte[]	imageData;
	@Nullable
	private final String	imageMimeType;

	private AiToolResult(String text, boolean error, @Nullable byte[] imageData, @Nullable String imageMimeType) {
		this.text = text;
		this.error = error;
		this.imageData = imageData;
		this.imageMimeType = imageMimeType;
	}

	public String getText() {
		return text;
	}

	public boolean isError() {
		return error;
	}

	/**
	 * Returns a copy of the encoded image or {@code null} if the result does not contain an image
	 * (see {@link #successWithImage(String, byte[], String)}).
	 */
	@Nullable
	public byte[] getImageData() {
		return imageData != null ? imageData.clone() : null;
	}

	/**
	 * Returns the MIME type of the image. The result is non-null if and only if {@link #getImageData()} is.
	 */
	@Nullable
	public String getImageMimeType() {
		return imageMimeType;
	}
}
