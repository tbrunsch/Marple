package dd.kms.marple.impl.aiagent.mcp;

import com.google.common.collect.ImmutableList;
import dd.kms.marple.api.aiagent.backend.AiTool;
import dd.kms.marple.api.aiagent.backend.AiToolResult;
import dd.kms.marple.api.evaluator.ExpressionEvaluator;
import dd.kms.zenodot.api.common.AccessModifier;
import dd.kms.zenodot.api.common.Nullable;
import dd.kms.zenodot.api.settings.ParserSettings;
import dd.kms.zenodot.api.settings.ParserSettingsBuilder;

import java.util.List;

import static dd.kms.marple.impl.aiagent.JsonUtils.getEnum;

/**
 * Tool that lets the agent change the minimum access modifiers for fields and methods of its evaluator.
 * Imports and the evaluation mode (static typing) cannot be changed by the agent: It uses fully qualified
 * class names instead. Since the system prompt describes this, there is no tool for reading the settings.
 * The agent's evaluator is separated from the user's evaluator (see {@link dd.kms.marple.impl.aiagent.AgentContext}),
 * so the changes do not affect the user.
 */
public class EvaluatorSettingsTools
{
	private static final String			SET_MINIMUM_ACCESS	= "set_minimum_access";

	/**
	 * The names of the tools created by {@link #createTools()}. Tools registered by the user must not use them.
	 */
	public static final List<String>	TOOL_NAMES			= ImmutableList.of(SET_MINIMUM_ACCESS);

	private final ExpressionEvaluator	evaluator;

	public EvaluatorSettingsTools(ExpressionEvaluator evaluator) {
		this.evaluator = evaluator;
	}

	public List<AiTool> createTools() {
		return ImmutableList.of(
			AiTool.builder(SET_MINIMUM_ACCESS,
					"Sets the minimum access modifier of fields and/or methods that can be accessed in expressions, e.g., PRIVATE to access all members. "
					+ "Only use this for analyzing the application state, not for changing it.",
					args -> setMinimumAccess(getEnum(args, "fields", AccessModifier.class), getEnum(args, "methods", AccessModifier.class)))
				.parameter("fields", AccessModifier.class, "Minimum access modifier for fields", false)
				.parameter("methods", AccessModifier.class, "Minimum access modifier for methods", false)
				.runInEventDispatchThread(true)
				.build()
		);
	}

	private AiToolResult setMinimumAccess(@Nullable AccessModifier fieldAccess, @Nullable AccessModifier methodAccess) {
		if (fieldAccess == null && methodAccess == null) {
			return AiToolResult.error("Specify at least one of the parameters 'fields' and 'methods'");
		}
		ParserSettings settings = evaluator.getParserSettings();
		ParserSettingsBuilder builder = settings.builder();
		if (fieldAccess != null) {
			builder.minimumFieldAccessModifier(fieldAccess);
		}
		if (methodAccess != null) {
			builder.minimumMethodAccessModifier(methodAccess);
		}
		ParserSettings newSettings = builder.build();
		evaluator.setParserSettings(newSettings);
		return AiToolResult.success("Minimum access: fields = " + newSettings.getMinimumFieldAccessModifier().name()
			+ ", methods = " + newSettings.getMinimumMethodAccessModifier().name());
	}
}
