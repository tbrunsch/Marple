package dd.kms.marple.impl.aiagent;

import com.google.common.base.Preconditions;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import dd.kms.marple.api.aiagent.AiAgentViewUI;
import dd.kms.marple.api.aiagent.backend.AiAgentFactorySupplier;
import dd.kms.marple.api.aiagent.backend.AiTool;
import dd.kms.marple.api.settings.visual.VisualSettingsBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Builder for the {@link AiAgentViewSettings}. Changes made after {@link #register(VisualSettingsBuilder)}
 * do not affect the registered view.
 */
public class AiAgentViewUIImpl implements AiAgentViewUI
{
	private final AiAgentFactorySupplier			agentFactorySupplier;
	private String									systemPromptAddition	= "";
	private final Map<String, String>				variableDescriptions	= new LinkedHashMap<>();
	private final List<Function<Object, AiTool>>	toolFactories			= new ArrayList<>();

	public AiAgentViewUIImpl(AiAgentFactorySupplier agentFactorySupplier) {
		this.agentFactorySupplier = Preconditions.checkNotNull(agentFactorySupplier, "The agent factory supplier must not be null");
	}

	@Override
	public AiAgentViewUI systemPromptAddition(String systemPromptAddition) {
		this.systemPromptAddition = systemPromptAddition;
		return this;
	}

	@Override
	public AiAgentViewUI variableDescription(String variableName, String description) {
		variableDescriptions.put(Preconditions.checkNotNull(variableName), Preconditions.checkNotNull(description));
		return this;
	}

	@Override
	public AiAgentViewUI tool(Function<Object, AiTool> toolFactory) {
		toolFactories.add(Preconditions.checkNotNull(toolFactory, "The tool factory must not be null"));
		return this;
	}

	@Override
	public VisualSettingsBuilder register(VisualSettingsBuilder visualSettingsBuilder) {
		AiAgentViewSettings settings = new AiAgentViewSettings(agentFactorySupplier, systemPromptAddition, ImmutableMap.copyOf(variableDescriptions), ImmutableList.copyOf(toolFactories));
		return visualSettingsBuilder.objectView(Object.class, (object, context) -> new AiAgentView(object, context, settings));
	}
}
