package dd.kms.marple.impl.aiagent;

import com.google.common.collect.ImmutableMap;
import dd.kms.marple.api.aiagent.backend.AiTool;
import dd.kms.marple.api.aiagent.backend.AiAgentFactory;
import dd.kms.marple.api.aiagent.backend.AiAgentFactorySupplier;
import dd.kms.zenodot.api.common.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Settings shared by all AI views of one registration (see {@link AiAgentViewUIImpl#register}). The object
 * lives as long as the registered inspection settings. "Auto approve" is deliberately not persisted: It is
 * off whenever the application is started.<br>
 * <br>
 * All methods except {@link #getSystemPrompt()}, {@link #getVariableDescriptions()} and {@link #getToolFactories()} must be called on the event dispatch thread.
 */
class AiAgentViewSettings
{
	private final AiAgentFactorySupplier	agentFactorySupplier;
	private final String					systemPrompt;
	/**
	 * Maps names of the user's variables to their descriptions (see {@link dd.kms.marple.api.aiagent.AiAgentViewUI#variableDescription(String, String)})
	 */
	private final ImmutableMap<String, String>	variableDescriptions;
	/**
	 * The tool factories registered by the user (see {@link dd.kms.marple.api.aiagent.AiAgentViewUI#tool(Function)})
	 */
	private final List<Function<Object, AiTool>>	toolFactories;
	/**
	 * The factory provided by the supplier. It is {@code null} as long as the supplier has not
	 * succeeded yet.
	 */
	@Nullable
	private AiAgentFactory					agentFactory;
	private boolean							autoApprove				= false;
	/**
	 * Whether the agent is asked to suggest follow-up messages (see {@link AiAgentAnswer}). It is not persisted either.
	 */
	private boolean							suggestionsEnabled		= true;
	private final List<Runnable>			autoApproveListeners	= new ArrayList<>();

	AiAgentViewSettings(AiAgentFactorySupplier agentFactorySupplier, String systemPromptAddition, ImmutableMap<String, String> variableDescriptions, List<Function<Object, AiTool>> toolFactories) {
		this.agentFactorySupplier = agentFactorySupplier;
		this.systemPrompt = createSystemPrompt(systemPromptAddition);
		this.variableDescriptions = variableDescriptions;
		this.toolFactories = toolFactories;
	}

	private static String createSystemPrompt(@Nullable String systemPromptAddition) {
		String baseSystemPrompt = Resources.loadText("SystemPrompt.md");
		return systemPromptAddition == null || systemPromptAddition.trim().isEmpty()
			? baseSystemPrompt
			: baseSystemPrompt + "\n\n" + systemPromptAddition;
	}

	/**
	 * Returns the agent factory. The supplier is only called until it succeeds: A successfully created
	 * factory is reused, a failure is retried with the next call.
	 *
	 * @throws IOException if the supplier fails to create the factory
	 */
	AiAgentFactory getAgentFactory() throws IOException {
		if (agentFactory == null) {
			agentFactory = Objects.requireNonNull(agentFactorySupplier.get(), "The agent factory supplier returned null");
		}
		return agentFactory;
	}

	/**
	 * Returns the system prompt including the addition. In contrast to the other methods, this method may be
	 * called from any thread because the system prompt is immutable.
	 */
	String getSystemPrompt() {
		return systemPrompt;
	}

	/**
	 * Maps names of the user's variables to their descriptions. Like {@link #getSystemPrompt()}, this method may be
	 * called from any thread because the map is immutable.
	 */
	ImmutableMap<String, String> getVariableDescriptions() {
		return variableDescriptions;
	}

	/**
	 * The tool factories registered by the user. Like {@link #getSystemPrompt()}, this method may be called from any
	 * thread because the list is immutable.
	 */
	List<Function<Object, AiTool>> getToolFactories() {
		return toolFactories;
	}

	boolean isSuggestionsEnabled() {
		return suggestionsEnabled;
	}

	void setSuggestionsEnabled(boolean suggestionsEnabled) {
		this.suggestionsEnabled = suggestionsEnabled;
	}

	boolean isAutoApprove() {
		return autoApprove;
	}

	void setAutoApprove(boolean autoApprove) {
		if (this.autoApprove == autoApprove) {
			return;
		}
		this.autoApprove = autoApprove;
		// iterate over a copy so listeners may add or remove listeners without causing a ConcurrentModificationException
		new ArrayList<>(autoApproveListeners).forEach(Runnable::run);
	}

	void addAutoApproveListener(Runnable listener) {
		autoApproveListeners.add(listener);
	}

	void removeAutoApproveListener(Runnable listener) {
		autoApproveListeners.remove(listener);
	}
}
