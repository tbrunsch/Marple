package dd.kms.marple.api.aiagent;

import dd.kms.marple.api.aiagent.backend.AiAgentFactorySupplier;
import dd.kms.marple.api.settings.visual.VisualSettingsBuilder;

/**
 * Registration helper for the "AI Agent" inspection view. The view lets the user chat with an AI agent
 * about the inspected object. The agent can query and manipulate the runtime state via tools
 * provided by an MCP server that runs inside the inspected JVM.<br>
 * <br>
 * Example:
 * <pre>
 * AiAgentViewUI.create(() -&gt; {
 *         Path sourceRootDirectory = findSourceRootDirectory();
 *         if (sourceRootDirectory == null) {
 *             throw new IOException("Cannot find the source code of the application");
 *         }
 *         return ClaudeCodeAgentFactoryBuilder.create(sourceRootDirectory).build();
 *     })
 *     .systemPromptAddition("The inspected application is ...")
 *     .register(visualSettingsBuilder);
 * </pre>
 * Alternatively, {@code ClaudeCodeAgentFactoryBuilder.create(null).build()} provides an agent without access to
 * the source code (see {@link dd.kms.marple.api.aiagent.claude.ClaudeCodeAgentFactoryBuilder#create(java.nio.file.Path)}).
 */
public interface AiAgentViewUI
{
	/**
	 * @param agentFactorySupplier	provides the factory that creates the agents. If it throws an exception,
	 *                              then the view displays the exception's message instead of the chat
	 *                              (see {@link AiAgentFactorySupplier}). If the factory can always be
	 *                              created, use {@code create(() -> agentFactory)}.
	 */
	static AiAgentViewUI create(AiAgentFactorySupplier agentFactorySupplier) {
		return new dd.kms.marple.impl.aiagent.AiAgentViewUIImpl(agentFactorySupplier);
	}

	/**
	 * Application specific information that is appended to the system prompt.
	 */
	AiAgentViewUI systemPromptAddition(String systemPromptAddition);

	/**
	 * Describes a predefined variable, e.g., what the referenced object is and what it can be used for. The agent
	 * receives the description when it lists the variables. Describing a variable that does not exist has no
	 * effect. Calling this method again for the same variable replaces the description.<br>
	 * <br>
	 * The description refers to the user's variable: It is not returned anymore if the agent overwrites the variable
	 * in its own evaluator during a conversation.
	 */
	AiAgentViewUI variableDescription(String variableName, String description);

	VisualSettingsBuilder register(VisualSettingsBuilder visualSettingsBuilder);
}
