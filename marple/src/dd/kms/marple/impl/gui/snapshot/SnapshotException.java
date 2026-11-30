package dd.kms.marple.impl.gui.snapshot;

/**
 * Thrown by {@link Snapshots} if no snapshot can be taken because the size of the snapshot is invalid (not positive)
 * or exceeds the specified maximum number of pixels. The check is performed before the image is allocated, so huge
 * targets (e.g., a table with many rows) do not cause an {@link OutOfMemoryError}.
 */
public class SnapshotException extends RuntimeException
{
	private final boolean	tooLarge;

	SnapshotException(boolean tooLarge, String message) {
		super(message);
		this.tooLarge = tooLarge;
	}

	/**
	 * Returns {@code true} if the snapshot would exceed the maximum number of pixels and {@code false} if its size is not positive
	 */
	public boolean isTooLarge() {
		return tooLarge;
	}
}
