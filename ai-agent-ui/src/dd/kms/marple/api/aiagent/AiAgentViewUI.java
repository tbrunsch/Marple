package dd.kms.marple.api.aiagent;

import dd.kms.marple.api.aiagent.backend.AiAgentFactorySupplier;
import dd.kms.marple.api.aiagent.backend.AiTool;
import dd.kms.marple.api.settings.visual.VisualSettingsBuilder;

import java.util.function.Function;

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
 * the source code (see {@link dd.kms.marple.api.aiagent.claude.ClaudeCodeAgentFactoryBuilder#create(java.nio.file.Path)}).<br>
 * <br>
 * <b>Security:</b> The agent has the same rights as the user who runs the inspected application. Its tools evaluate
 * arbitrary Java expressions in the inspected JVM without asking the user, e.g.,
 * {@code Runtime.getRuntime().exec(...)}, {@code Files.write(...)}, or {@code new URL(...).openStream()}. Hence, it can
 * run programs, change files, and access the network even if the user has to approve file changes and other tool
 * calls (see {@link dd.kms.marple.api.aiagent.claude.ClaudeCodeAgentFactoryBuilder}). These approvals keep a
 * well-behaving agent from making unwanted changes, but they are no security boundary: An agent that has been
 * manipulated by instructions hidden in the content it reads (prompt injection) can bypass them. Such content can
 * come from
 * <ul>
 *     <li>web pages (if tools like {@code WebSearch} or {@code WebFetch} are available),</li>
 *     <li>other MCP servers (e.g., wiki pages written by other people), and</li>
 *     <li>the inspected application itself (e.g., texts from files the application has loaded).</li>
 * </ul>
 * Furthermore, everything the agent inspects (object states, file contents, ...) is sent to the provider of the
 * agent's model. Only use the view with applications and data for which this is acceptable.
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

	/**
	 * Registers a factory for an application specific tool the agent can call in addition to Marple's tools, e.g., a
	 * tool that analyzes the inspected object in an application specific way. Like Marple's tools, the tool is offered
	 * by Marple's MCP server and can be called without approval. Its description tells the agent what it does and when
	 * to use it.<br>
	 * <br>
	 * The factory is called in the event dispatch thread whenever Marple creates the agent of a conversation, i.e., with
	 * the first message of a conversation and with the first message after returning to a conversation. Its argument is
	 * the inspected object ("this"), which may be {@code null} and does not change during a conversation. If the tool
	 * does not apply to that object, then the factory may return {@code null}. In that case, the tool is not offered
	 * in this conversation.<br>
	 * <br>
	 * The agent may call the tool concurrently. Hence, its implementation must be thread-safe or run in the event
	 * dispatch thread (see {@link AiTool.Builder#runInEventDispatchThread(boolean)}). The same holds for state the
	 * factory shares between the tools it creates.<br>
	 * <br>
	 * The names of the tools are checked when the factory has been called: If a name is no valid MCP tool name
	 * (letters, digits, {@code _} and {@code -}, at most 64 characters) or if it is already used by one of Marple's
	 * tools or by another registered tool, then the view displays an error instead of sending the message.
	 */
	AiAgentViewUI tool(Function<Object, AiTool> toolFactory);

	VisualSettingsBuilder register(VisualSettingsBuilder visualSettingsBuilder);
}
