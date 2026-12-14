package dd.kms.marple.api.aiagent.claude;

import dd.kms.marple.api.aiagent.backend.AiAgentFactory;
import dd.kms.marple.api.aiagent.backend.McpEndpoint;
import dd.kms.zenodot.api.common.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

/**
 * Helper for setting up agents based on the Claude Code CLI. Each agent runs one Claude Code process
 * in the specified working directory.<br>
 * <br>
 * Example:
 * <pre>
 * AiAgentViewUI.create(() -&gt; ClaudeCodeAgentFactoryBuilder.create(sourceRootDirectory).build())
 *     .register(visualSettingsBuilder);
 * </pre>
 * The agents use the headless mode of Claude Code ({@code claude -p} with stream-json input and output).
 * They have been tested with Claude Code 2.1.x. The version is not checked, so if another version does
 * not support the command line options or messages used, starting a request fails with an error message
 * that contains Claude Code's error output.<br>
 * <br>
 * Note: The approvals configured here do not restrict what the agent can do via Marple's tools (see the security
 * note in {@link dd.kms.marple.api.aiagent.AiAgentViewUI}). Every tool or MCP server that provides content from
 * untrusted sources increases the risk of prompt injection.
 */
public interface ClaudeCodeAgentFactoryBuilder
{
	/**
	 * @param workingDirectory	the directory the agents are started in. It should contain the source code of the
	 *                          inspected application. If it is {@code null} (e.g., because the source code cannot be
	 *                          found), then the agents are started in an empty temporary directory and are told that
	 *                          the source code is not available. They can still read and, with approval, change
	 *                          files (e.g., for writing documentation), but have to ask the user where. A non-null
	 *                          directory is validated by {@link #build()}.
	 */
	static ClaudeCodeAgentFactoryBuilder create(@Nullable Path workingDirectory) {
		return new dd.kms.marple.impl.aiagent.claude.ClaudeCodeAgentFactoryBuilderImpl(workingDirectory);
	}

	/**
	 * The Claude Code executable. Default: {@code claude} (resolved via PATH)
	 */
	ClaudeCodeAgentFactoryBuilder executable(String executable);

	/**
	 * Makes an additional built-in Claude Code tool available, e.g., {@code "WebSearch"} or {@code "WebFetch"}.
	 * By default, the agents can use {@code Read}, {@code Grep}, and {@code Glob} without approval and
	 * {@code Edit} and {@code Write} with approval.<br>
	 * <br>
	 * {@code Edit} and {@code Write} are rejected without asking if the user has selected the scope
	 * "Running application". Other tools that require approval are not affected by the scope: The user is
	 * always asked.<br>
	 * <br>
	 * The first registration of a tool wins: Registering a tool again with the same approval flag has no
	 * effect, registering it with a different flag results in an exception.<br>
	 * <br>
	 * Note: Tools that modify files should require approval. Tools that access the web can load content
	 * with instructions that make the agent misuse its access to the inspected application (e.g., evaluating
	 * arbitrary expressions).
	 *
	 * @param tool				the name of the tool (without arguments like in {@code "Bash(git *)"})
	 * @param requiresApproval	if {@code true}, then the user has to approve each call of the tool
	 *                          (like file changes). Otherwise, the tool is used without asking.
	 * @throws IllegalArgumentException if the tool has already been registered with a different approval flag
	 */
	ClaudeCodeAgentFactoryBuilder addTool(String tool, boolean requiresApproval);

	/**
	 * Specifies whether the agents may use the MCP servers configured in Claude Code's configuration in addition to
	 * Marple's own MCP server. Default: {@code false}: Claude Code is started with {@code --strict-mcp-config}, so only
	 * Marple's MCP server is available.<br>
	 * <br>
	 * If enabled, then Claude Code loads all MCP servers it would load in the working directory:
	 * <ul>
	 *     <li>
	 *         Servers configured with user scope (e.g., via {@code claude mcp add --scope user}) are always available.
	 *     </li>
	 *     <li>
	 *         Servers configured with local scope or in a {@code .mcp.json} file (project scope) are only available if the
	 *         working directory is the corresponding project directory. Agents without working directory
	 *         (see {@link #create(Path)}) only see servers with user scope. Servers in a {@code .mcp.json} file must have
	 *         been approved for the project in Claude Code.
	 *     </li>
	 * </ul>
	 * Permissions:
	 * <ul>
	 *     <li>
	 *         Every call of a tool of these servers requires the user's approval, unless the server is allowed via
	 *         {@link #allowMcpServer(String)}. These approvals are not affected by the scope "Running application",
	 *         but by "Auto approve".
	 *     </li>
	 *     <li>
	 *         The resources of these servers can be read without approval: The built-in tools {@code ListMcpResourcesTool}
	 *         and {@code ReadMcpResourceTool} are made available automatically.
	 *     </li>
	 * </ul>
	 * The system prompt only describes Marple's MCP server. The agent sees the tools of the other servers, but it decides
	 * on its own whether to use them. If a server should be used for certain questions, describe it in the system prompt
	 * addition (see {@link dd.kms.marple.api.aiagent.AiAgentViewUI#systemPromptAddition(String)}) and reference it by the
	 * name it has been configured with. Its tools are called {@code mcp__<server name>__<tool name>}. Example:
	 * <pre>
	 * The MCP server "docs" provides the user manual of the inspected application as resources. Read the relevant
	 * resources before answering questions about how to use the application.
	 * </pre>
	 * Note: Content of other servers (e.g., web pages) can contain instructions that make the agent misuse its access to
	 * the inspected application (e.g., evaluating arbitrary expressions).
	 */
	ClaudeCodeAgentFactoryBuilder useConfiguredMcpServers(boolean useConfiguredMcpServers);

	/**
	 * Makes an additional MCP server (Streamable HTTP transport) available to the agents, independent of Claude Code's
	 * configuration. In contrast to {@link #useConfiguredMcpServers(boolean)}, this makes exactly this server available
	 * and not all servers the user has configured. A typical use case is an MCP server of the inspected application
	 * itself: The application knows the URL and the token of its own server, so the agent cannot accidentally connect to
	 * the server of another instance of the application.<br>
	 * <br>
	 * The supplier is called whenever a Claude Code process is started, i.e., at the first request of a conversation
	 * and after the process has terminated (e.g., because a request has been canceled). If it returns {@code null}
	 * (e.g., because the server is not running), then the server is not available for that process. A running process
	 * keeps the endpoint it has been started with: If the server is started later or restarted with another URL or
	 * token, then the agent only notices this in its next process.<br>
	 * <br>
	 * Permissions: Like for configured MCP servers, every call of a tool of this server requires the user's approval
	 * unless the server is allowed via {@link #allowMcpServer(String)}. The built-in tools for reading resources
	 * ({@code ListMcpResourcesTool} and {@code ReadMcpResourceTool}) are made available automatically.<br>
	 * <br>
	 * The system prompt only describes Marple's MCP server. If the agent should use this server for certain questions,
	 * describe it in the system prompt addition (see {@link dd.kms.marple.api.aiagent.AiAgentViewUI#systemPromptAddition(String)}).
	 *
	 * @param serverName		the name under which the server is registered at the agent. Its tools are called
	 *                          {@code mcp__<server name>__<tool name>}. It must differ from the name of Marple's own
	 *                          MCP server ({@code "marple"}). Otherwise, every request fails.
	 * @param endpointSupplier	provides the URL and the bearer token of the server, or {@code null} if the server is
	 *                          currently not available. It is called in the thread that sends the request to the agent,
	 *                          not in the event dispatch thread. If it throws an exception, then the request fails
	 *                          with that exception.
	 * @throws IllegalArgumentException if the name is empty, contains characters that are not allowed in server names,
	 *                                  or if a server with that name has already been added
	 */
	ClaudeCodeAgentFactoryBuilder addMcpServer(String serverName, Supplier<McpEndpoint> endpointSupplier);

	/**
	 * Allows the agents to call all tools of the specified MCP server without asking the user. By default, every call
	 * of a tool of an MCP server other than Marple's own server requires approval.<br>
	 * <br>
	 * This only has an effect if the server is available, i.e., if it has been added via
	 * {@link #addMcpServer(String, Supplier)}, if it is configured in Claude Code's configuration and
	 * {@link #useConfiguredMcpServers(boolean)} is enabled, or if it is specified via {@code --mcp-config} in the
	 * {@link #additionalArguments(List) additional arguments}. Allowing a server that is not available has no effect.
	 * In the last case, the built-in tools for reading resources ({@code ListMcpResourcesTool} and
	 * {@code ReadMcpResourceTool}) are not made available automatically: Register them via {@link #addTool(String, boolean)}
	 * if needed.<br>
	 * <br>
	 * Note: Only allow servers whose tools cannot do harm, e.g., read-only servers. Content of the server (e.g., web pages)
	 * can contain instructions that make the agent misuse its access to the inspected application.
	 *
	 * @param serverName	the name the server has been configured with (the {@code <server name>} in the tool names
	 *                      {@code mcp__<server name>__<tool name>})
	 * @throws IllegalArgumentException if the name is empty or contains characters that are not allowed in server names
	 */
	ClaudeCodeAgentFactoryBuilder allowMcpServer(String serverName);

	/**
	 * Additional command line arguments, e.g., {@code --model <model>}
	 */
	ClaudeCodeAgentFactoryBuilder additionalArguments(List<String> additionalArguments);

	/**
	 * Creates the factory. Changes of the builder made afterwards do not affect the factory.
	 *
	 * @throws IOException if the specified working directory is not an existing directory or if the empty
	 *                     directory for agents without working directory cannot be created
	 */
	AiAgentFactory build() throws IOException;
}
