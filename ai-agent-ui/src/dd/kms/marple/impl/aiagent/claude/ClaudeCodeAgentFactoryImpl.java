package dd.kms.marple.impl.aiagent.claude;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import dd.kms.marple.api.aiagent.backend.AiAgent;
import dd.kms.marple.api.aiagent.backend.AiAgentEnvironment;
import dd.kms.marple.api.aiagent.backend.AiAgentFactory;
import dd.kms.marple.api.aiagent.backend.McpEndpoint;
import dd.kms.zenodot.api.common.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

class ClaudeCodeAgentFactoryImpl implements AiAgentFactory
{
	private final String						executable;
	private final Path							workingDirectory;
	/**
	 * {@code false} if the agents are started in an empty directory because no working directory has been specified
	 */
	private final boolean										sourceCodeAvailable;
	private final ImmutableMap<String, Boolean>					tools;
	private final ImmutableList<String>							additionalArguments;
	private final boolean										useConfiguredMcpServers;
	private final ImmutableMap<String, Supplier<McpEndpoint>>	additionalMcpServers;
	private final ImmutableSet<String>							allowedMcpServers;

	ClaudeCodeAgentFactoryImpl(String executable, Path workingDirectory, boolean sourceCodeAvailable, ImmutableMap<String, Boolean> tools, List<String> additionalArguments, boolean useConfiguredMcpServers, ImmutableMap<String, Supplier<McpEndpoint>> additionalMcpServers, ImmutableSet<String> allowedMcpServers) {
		this.executable = executable;
		this.workingDirectory = workingDirectory;
		this.sourceCodeAvailable = sourceCodeAvailable;
		this.tools = tools;
		this.additionalArguments = ImmutableList.copyOf(additionalArguments);
		this.useConfiguredMcpServers = useConfiguredMcpServers;
		this.additionalMcpServers = additionalMcpServers;
		this.allowedMcpServers = allowedMcpServers;
	}

	@Override
	public AiAgent createAgent(AiAgentEnvironment environment, @Nullable Object resumeState) {
		return new ClaudeCodeAgent(executable, workingDirectory, sourceCodeAvailable, tools, additionalArguments, useConfiguredMcpServers, additionalMcpServers, allowedMcpServers, environment, resumeState);
	}

	@Override
	public Path getWorkingDirectory() {
		return workingDirectory;
	}

	@Override
	public boolean isSourceCodeAvailable() {
		return sourceCodeAvailable;
	}
}
