package dd.kms.marple.impl.aiagent.claude;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import dd.kms.marple.api.aiagent.backend.AiAgentFactory;
import dd.kms.marple.api.aiagent.backend.McpEndpoint;
import dd.kms.marple.api.aiagent.claude.ClaudeCodeAgentFactoryBuilder;
import dd.kms.zenodot.api.common.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public class ClaudeCodeAgentFactoryBuilderImpl implements ClaudeCodeAgentFactoryBuilder
{
	/**
	 * Name of the empty directory (in the temp directory) agents without working directory are started in. It
	 * is the same for all factories because Claude Code stores the sessions per directory: Resuming a session
	 * requires the same directory.
	 */
	private static final String			EMPTY_DIRECTORY_NAME	= "marple-ai-agent";
	/**
	 * Built-in tools that are required for reading the resources of MCP servers. Marple's MCP server does not provide
	 * resources, so they are only made available if other MCP servers are used.
	 */
	private static final List<String>	MCP_RESOURCE_TOOLS		= ImmutableList.of("ListMcpResourcesTool", "ReadMcpResourceTool");
	/**
	 * Characters allowed in names of MCP servers. The names become part of the tool names in {@code --allowedTools},
	 * so separators like commas, spaces, and parentheses must not occur.
	 */
	private static final Pattern		MCP_SERVER_NAME_PATTERN	= Pattern.compile("[A-Za-z0-9_.-]+");

	@Nullable
	private final Path					workingDirectory;
	private String						executable				= "claude";
	/**
	 * Maps the available built-in tools to whether they require approval
	 */
	private final Map<String, Boolean>	tools					= new LinkedHashMap<>();
	private List<String>				additionalArguments		= ImmutableList.of();
	private boolean						useConfiguredMcpServers	= false;
	private final Set<String>			allowedMcpServers		= new LinkedHashSet<>();
	/**
	 * MCP servers that are passed to Claude Code in addition to Marple's MCP server, independent of its configuration
	 */
	private final Map<String, Supplier<McpEndpoint>>	additionalMcpServers	= new LinkedHashMap<>();

	public ClaudeCodeAgentFactoryBuilderImpl(@Nullable Path workingDirectory) {
		this.workingDirectory = workingDirectory;
		addTool("Read", false);
		addTool("Grep", false);
		addTool("Glob", false);
		addTool("Edit", true);
		addTool("Write", true);
	}

	@Override
	public ClaudeCodeAgentFactoryBuilder executable(String executable) {
		this.executable = executable;
		return this;
	}

	@Override
	public ClaudeCodeAgentFactoryBuilder addTool(String tool, boolean requiresApproval) {
		Objects.requireNonNull(tool);
		Boolean registeredRequiresApproval = tools.get(tool);
		if (registeredRequiresApproval == null) {
			tools.put(tool, requiresApproval);
		} else if (registeredRequiresApproval != requiresApproval) {
			throw new IllegalArgumentException("The tool '" + tool + "' has already been registered "
				+ (registeredRequiresApproval ? "with" : "without") + " approval");
		}
		return this;
	}

	@Override
	public ClaudeCodeAgentFactoryBuilder useConfiguredMcpServers(boolean useConfiguredMcpServers) {
		this.useConfiguredMcpServers = useConfiguredMcpServers;
		return this;
	}

	@Override
	public ClaudeCodeAgentFactoryBuilder addMcpServer(String serverName, Supplier<McpEndpoint> endpointSupplier) {
		checkMcpServerName(serverName);
		Objects.requireNonNull(endpointSupplier);
		if (additionalMcpServers.containsKey(serverName)) {
			throw new IllegalArgumentException("The MCP server '" + serverName + "' has already been added");
		}
		additionalMcpServers.put(serverName, endpointSupplier);
		return this;
	}

	@Override
	public ClaudeCodeAgentFactoryBuilder allowMcpServer(String serverName) {
		checkMcpServerName(serverName);
		allowedMcpServers.add(serverName);
		return this;
	}

	private static void checkMcpServerName(String serverName) {
		if (!MCP_SERVER_NAME_PATTERN.matcher(serverName).matches()) {
			throw new IllegalArgumentException("Invalid name of an MCP server: '" + serverName + "'");
		}
	}

	@Override
	public ClaudeCodeAgentFactoryBuilder additionalArguments(List<String> additionalArguments) {
		this.additionalArguments = ImmutableList.copyOf(additionalArguments);
		return this;
	}

	@Override
	public AiAgentFactory build() throws IOException {
		boolean sourceCodeAvailable = workingDirectory != null;
		Path directory = sourceCodeAvailable ? workingDirectory : createEmptyDirectory();
		if (!Files.isDirectory(directory)) {
			throw new IOException("The working directory '" + directory + "' does not exist or is not a directory");
		}
		Map<String, Boolean> effectiveTools = new LinkedHashMap<>(tools);
		if (useConfiguredMcpServers || !additionalMcpServers.isEmpty()) {
			// reading resources does not change anything => no approval (unless the tools have been registered explicitly)
			MCP_RESOURCE_TOOLS.forEach(tool -> effectiveTools.putIfAbsent(tool, false));
		}
		return new ClaudeCodeAgentFactoryImpl(executable, directory, sourceCodeAvailable, ImmutableMap.copyOf(effectiveTools), additionalArguments, useConfiguredMcpServers, ImmutableMap.copyOf(additionalMcpServers), ImmutableSet.copyOf(allowedMcpServers));
	}

	private static Path createEmptyDirectory() throws IOException {
		Path directory = Paths.get(System.getProperty("java.io.tmpdir"), EMPTY_DIRECTORY_NAME);
		try {
			return Files.createDirectories(directory);
		} catch (IOException e) {
			throw new IOException("Cannot create the directory '" + directory + "' for the AI agent: " + e.getMessage(), e);
		}
	}
}
