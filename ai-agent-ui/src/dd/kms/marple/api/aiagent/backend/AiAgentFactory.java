package dd.kms.marple.api.aiagent.backend;

import dd.kms.zenodot.api.common.Nullable;

import java.nio.file.Path;

/**
 * Creates the agents for the "AI Agent" view (see {@link AiAgentFactorySupplier}).
 */
public interface AiAgentFactory
{
	/**
	 * Creates a new agent. This method is called on the event dispatch thread and must not block for a long
	 * time: The agent must be started lazily on the first request (see {@link AiAgent#sendRequest(String, AiAgentListener)}),
	 * which is sent outside the event dispatch thread.
	 *
	 * @param resumeState	the resume state of a previous agent (see {@link AiAgent#getResumeState()})
	 *                      or {@code null} if a new conversation should be started
	 */
	AiAgent createAgent(AiAgentEnvironment environment, @Nullable Object resumeState);

	/**
	 * The directory the agents work in. It is displayed in the view, so the user knows where files with relative
	 * paths are located. Returns {@code null} if the agents have no working directory.
	 */
	@Nullable
	Path getWorkingDirectory();

	/**
	 * Returns {@code false} if the working directory does not contain the source code of the inspected application
	 * (e.g., because it is a temporary directory). This is displayed next to the working directory.
	 */
	boolean isSourceCodeAvailable();
}
