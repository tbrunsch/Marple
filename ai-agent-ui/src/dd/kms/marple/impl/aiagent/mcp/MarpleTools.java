package dd.kms.marple.impl.aiagent.mcp;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Multimap;
import com.google.gson.*;
import dd.kms.marple.api.InspectionContext;
import dd.kms.marple.api.ObjectInspectionFramework;
import dd.kms.marple.api.aiagent.backend.AiTool;
import dd.kms.marple.api.aiagent.backend.AiToolResult;
import dd.kms.marple.api.evaluator.Variable;
import dd.kms.marple.api.settings.components.ComponentHierarchy;
import dd.kms.marple.impl.aiagent.AgentContext;
import dd.kms.marple.impl.common.ReflectionUtils;
import dd.kms.marple.impl.gui.snapshot.SnapshotException;
import dd.kms.marple.impl.gui.snapshot.Snapshots;
import dd.kms.zenodot.api.ParseException;
import dd.kms.zenodot.api.common.GeneralizedField;
import dd.kms.zenodot.api.common.Nullable;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.regex.Pattern;

import static dd.kms.marple.impl.aiagent.JsonUtils.getInteger;
import static dd.kms.marple.impl.aiagent.JsonUtils.getString;

/**
 * Tools that give the agent access to the inspected object ("this"), the Swing component hierarchy,
 * expression evaluation and variables. All tools are executed on the event dispatch thread. Expressions are
 * evaluated with the agent's own evaluator (see {@link AgentContext}).
 */
public class MarpleTools
{
	private static final String		GET_OBJECT_INFO					= "get_object_info";
	private static final String		GET_COMPONENT_HIERARCHY			= "get_component_hierarchy";
	private static final String		GET_FIELDS						= "get_fields";
	private static final String		EVALUATE_EXPRESSION				= "evaluate_expression";
	private static final String		LIST_VARIABLES					= "list_variables";
	private static final String		TAKE_SNAPSHOT					= "take_snapshot";
	private static final String		DELETE_VARIABLE					= "delete_variable";

	/**
	 * The names of the tools created by {@link #createTools()}. Tools registered by the user must not use them.
	 */
	public static final List<String>	TOOL_NAMES	= ImmutableList.of(GET_OBJECT_INFO, GET_COMPONENT_HIERARCHY, GET_FIELDS, EVALUATE_EXPRESSION, LIST_VARIABLES, TAKE_SNAPSHOT, DELETE_VARIABLE);

	private static final int		MAX_DISPLAY_TEXT_LENGTH			= 500;
	/**
	 * Maximum length of display texts in lists (fields, component hierarchy). Display texts of Swing components
	 * contain their {@code toString()} representation, which is long and rarely relevant there.
	 */
	private static final int		MAX_LIST_DISPLAY_TEXT_LENGTH	= 150;
	private static final int		MAX_NUM_FIELDS					= 300;
	private static final Pattern	IDENTIFIER_PATTERN				= Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");
	private static final String		EXPRESSION_DESCRIPTION			= "Optional Zenodot expression evaluated in the context of \"this\" (default: \"this\").";
	/**
	 * Compact JSON: Pretty printing would only cost the agent tokens
	 */
	private static final Gson		GSON							= new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

	/**
	 * Maximum number of pixels of a snapshot sent to the agent (a full HD screen). Larger snapshots are scaled down.
	 * This is enough for analyzing the layout of a window, and details can be checked via snapshots of smaller
	 * components. Larger images would block the event dispatch thread while being encoded, need much memory in the
	 * inspected application, and cost the agent many tokens.
	 */
	private static final int		MAX_SENT_PIXELS			= 1920 * 1080;

	private final InspectionContext	context;
	@Nullable
	private final Object			thisValue;
	private final AgentContext		agentContext;
	/**
	 * Maps names of the user's variables to their descriptions
	 */
	private final ImmutableMap<String, String>	variableDescriptions;

	/**
	 * @param thisValue				the inspected object. It does not change during a conversation: A conversation belongs to one object.
	 * @param variableDescriptions	maps names of the user's variables to their descriptions
	 */
	public MarpleTools(InspectionContext context, @Nullable Object thisValue, AgentContext agentContext, ImmutableMap<String, String> variableDescriptions) {
		this.context = context;
		this.thisValue = thisValue;
		this.agentContext = agentContext;
		this.variableDescriptions = variableDescriptions;
	}

	public List<AiTool> createTools() {
		return ImmutableList.of(
			AiTool.builder(GET_OBJECT_INFO,
					"Returns information about \"this\" or the result of the expression: "
					+ "class, superclasses (without java.lang.Object), all implemented interfaces, display text and identity hash code.",
					args -> getObjectInfo(getString(args, "expression")))
				.parameter("expression", "string", EXPRESSION_DESCRIPTION, false)
				.runInEventDispatchThread(true)
				.build(),
			AiTool.builder(GET_COMPONENT_HIERARCHY,
					"Returns the component hierarchy from the root window down to \"this\" or to the result of the specified expression, which must be a java.awt.Component. "
					+ "For each component it lists the fields of components in the hierarchy that reference it. These fields indicate where in the source code the component is created or held.",
					args -> getComponentHierarchy(getString(args, "expression")))
				.parameter("expression", "string", "Optional Zenodot expression evaluated in the context of \"this\" that yields a component (default: \"this\").", false)
				.runInEventDispatchThread(true)
				.build(),
			AiTool.builder(GET_FIELDS,
					"Returns the fields (including inherited and private ones) of \"this\" or of the result of the expression, grouped by declaring class: "
					+ "name, modifiers, declared type, runtime type of the value (only if it differs) and display text of the value.",
					args -> getFields(getString(args, "expression")))
				.parameter("expression", "string", EXPRESSION_DESCRIPTION, false)
				.runInEventDispatchThread(true)
				.build(),
			AiTool.builder(EVALUATE_EXPRESSION,
					"Evaluates a single Zenodot expression in the context of \"this\" and returns the runtime type and display text of the result. "
					+ "Expressions may have side effects, e.g., changing Swing components (remember to call revalidate()/repaint()).",
					args -> evaluateExpression(getRequiredString(args, "expression"), getString(args, "variableName")))
				.parameter("expression", "string", "The expression to evaluate", true)
				.parameter("variableName", "string", "Optional name of a variable to store the result in; it can be referenced by name in later expressions. An existing variable with that name is replaced.", false)
				.runInEventDispatchThread(true)
				.build(),
			AiTool.builder(LIST_VARIABLES,
					"Lists all Marple variables that can be referenced in expressions: name, type, display text of the value, "
					+ "and the flags final and createdByAgent (you have created it in this conversation), which are only listed if true."
					+ (variableDescriptions.isEmpty() ? "" : " Some of them have a description that explains what they are and how to use them."),
					args -> listVariables())
				.runInEventDispatchThread(true)
				.build(),
			AiTool.builder(TAKE_SNAPSHOT,
					"Takes a snapshot (PNG image) of \"this\" or of the result of the expression, which must be a window (e.g., JFrame, JDialog, JWindow), "
					+ "a Swing component (JComponent), an image or an icon. Use it only if a visual result cannot be checked via expressions (e.g., layout, truncated texts, overlapping components, colors), "
					+ "if you are unsure whether a change has the intended visual effect, or if the user asks for it. Prefer snapshots of the smallest relevant component. "
					+ "Covered components are captured too. Not included are window decorations (title bar, border), natively rendered content (e.g., AWT Canvas, OpenGL) "
					+ "and popups (e.g., open combo box lists, tool tips), which are separate windows. "
					+ "Snapshots with more than " + MAX_SENT_PIXELS + " pixels are scaled down keeping the aspect ratio. "
					+ "Use maxWidth and maxHeight to scale them down further, e.g., if an image is too large for you.",
					args -> takeSnapshot(getString(args, "expression"), getInteger(args, "maxWidth"), getInteger(args, "maxHeight")))
				.parameter("expression", "string", EXPRESSION_DESCRIPTION, false)
				.parameter("maxWidth", "integer", "Optional maximum width of the image in pixels", false)
				.parameter("maxHeight", "integer", "Optional maximum height of the image in pixels", false)
				.runInEventDispatchThread(true)
				.build(),
			AiTool.builder(DELETE_VARIABLE,
					"Deletes a Marple variable.",
					args -> deleteVariable(getRequiredString(args, "name")))
				.parameter("name", "string", "Name of the variable to delete", true)
				.runInEventDispatchThread(true)
				.build()
		);
	}

	private AiToolResult getObjectInfo(@Nullable String expression) {
		Object target;
		try {
			target = getTarget(expression);
		} catch (ParseException e) {
			return parseError(e);
		}
		JsonObject result = describeObject(target);
		if (target != null) {
			// decimal like in the display texts ("<simple class name>@<identity hash code>")
			result.addProperty("identityHashCode", System.identityHashCode(target));

			JsonArray superclasses = new JsonArray();
			for (Class<?> superclass = target.getClass().getSuperclass(); superclass != null && superclass != Object.class; superclass = superclass.getSuperclass()) {
				superclasses.add(superclass.getName());
			}
			result.add("superclasses", superclasses);

			JsonArray interfaces = new JsonArray();
			for (Class<?> implementedInterface : ReflectionUtils.getAllInterfaces(target.getClass())) {
				interfaces.add(implementedInterface.getName());
			}
			result.add("interfaces", interfaces);
		}
		return success(result);
	}

	private AiToolResult getComponentHierarchy(@Nullable String expression) {
		Object target;
		try {
			target = getTarget(expression);
		} catch (ParseException e) {
			return parseError(e);
		}
		if (!(target instanceof Component)) {
			String type = target == null ? "null" : target.getClass().getName();
			if (!isEmpty(expression)) {
				return AiToolResult.error("The result of the expression is not a java.awt.Component, but " + type);
			}
			// "this" may be a sub-component (e.g., a table cell value) whose component is not known to the agent
			return AiToolResult.error("\"this\" is not a java.awt.Component, but " + type + ". If the user inspects a sub-component "
				+ "(e.g., a table cell value or a tree node), ask the user which component it belongs to or reach that component via an expression.");
		}
		ComponentHierarchy hierarchy = ObjectInspectionFramework.getComponentHierarchy((Component) target);
		Multimap<Object, GeneralizedField> referencingFields = ObjectInspectionFramework.findReferencingFields(hierarchy);
		List<Object> components = hierarchy.getComponents();

		// the order (root first) is described in the tool description
		JsonArray entries = new JsonArray();
		for (Object component : components) {
			JsonObject entry = describeObject(component, MAX_LIST_DISPLAY_TEXT_LENGTH);
			JsonArray fields = new JsonArray();
			for (GeneralizedField field : referencingFields.get(component)) {
				fields.add(field.getDeclaringClass().getName() + "." + field.getName());
			}
			if (fields.size() > 0) {
				entry.add("referencedByFields", fields);
			}
			entries.add(entry);
		}
		return success(entries);
	}

	private AiToolResult getFields(@Nullable String expression) {
		Object target;
		try {
			target = getTarget(expression);
		} catch (ParseException e) {
			return parseError(e);
		}
		if (target == null) {
			return AiToolResult.error("The object is null");
		}
		// fields are grouped by declaring class such that each class name is listed only once
		JsonArray classes = new JsonArray();
		int numFields = 0;
		boolean truncated = false;
		for (Class<?> clazz = target.getClass(); clazz != null && !truncated; clazz = clazz.getSuperclass()) {
			JsonArray fields = new JsonArray();
			for (Field field : clazz.getDeclaredFields()) {
				if (field.isSynthetic()) {
					continue;
				}
				if (numFields++ >= MAX_NUM_FIELDS) {
					truncated = true;
					break;
				}
				fields.add(describeField(field, target));
			}
			if (fields.size() > 0) {
				JsonObject classObject = new JsonObject();
				classObject.addProperty("declaringClass", clazz.getName());
				classObject.add("fields", fields);
				classes.add(classObject);
			}
		}
		JsonObject result = new JsonObject();
		result.add("object", describeObject(target));
		result.add("fieldsByClass", classes);
		if (truncated) {
			result.addProperty("note", "Only the first " + MAX_NUM_FIELDS + " fields are listed");
		}
		return success(result);
	}

	/**
	 * @return "this" if no expression is specified, otherwise the result of the expression evaluated in the context of "this"
	 */
	@Nullable
	private Object getTarget(@Nullable String expression) throws ParseException {
		return isEmpty(expression) ? thisValue : agentContext.getEvaluator().evaluate(expression, thisValue);
	}

	private static boolean isEmpty(@Nullable String expression) {
		return expression == null || expression.trim().isEmpty();
	}

	private JsonObject describeField(Field field, Object target) {
		JsonObject fieldObject = new JsonObject();
		fieldObject.addProperty("name", field.getName());
		fieldObject.addProperty("declaredType", field.getGenericType().getTypeName());
		fieldObject.addProperty("modifiers", Modifier.toString(field.getModifiers()));
		try {
			field.setAccessible(true);
			Object value = field.get(Modifier.isStatic(field.getModifiers()) ? null : target);
			// the runtime type of null and of primitive values (wrapper classes) adds no information
			Class<?> fieldType = field.getType();
			if (value != null && !fieldType.isPrimitive() && value.getClass() != fieldType) {
				fieldObject.addProperty("runtimeType", value.getClass().getName());
			}
			fieldObject.addProperty("displayText", getDisplayText(value, MAX_LIST_DISPLAY_TEXT_LENGTH));
		} catch (Throwable t) {
			fieldObject.addProperty("error", "Cannot access field: " + t);
		}
		return fieldObject;
	}

	private AiToolResult evaluateExpression(String expression, @Nullable String variableName) {
		if (variableName != null && !IDENTIFIER_PATTERN.matcher(variableName).matches()) {
			return AiToolResult.error("Invalid variable name: '" + variableName + "'");
		}
		Object value;
		try {
			value = agentContext.getEvaluator().evaluate(expression, thisValue);
		} catch (ParseException e) {
			return parseError(e);
		}
		if (variableName != null) {
			agentContext.store(variableName, value);
		}
		return success(describeObject(value));
	}

	private AiToolResult listVariables() {
		JsonArray variables = new JsonArray();
		for (Variable variable : agentContext.getEvaluator().getVariables()) {
			JsonObject variableObject = new JsonObject();
			variableObject.addProperty("name", variable.getName());
			variableObject.addProperty("type", variable.getType().getName());
			variableObject.addProperty("displayText", getDisplayText(variable.getValue()));
			if (variable.isFinal()) {
				variableObject.addProperty("final", true);
			}
			boolean createdByAgent = agentContext.isAgentVariable(variable.getName());
			if (createdByAgent) {
				variableObject.addProperty("createdByAgent", true);
			}
			String description = createdByAgent ? null : variableDescriptions.get(variable.getName());
			if (description != null) {
				// the description belongs to the user's variable: it does not apply anymore if the agent has overwritten it
				variableObject.addProperty("description", description);
			}
			variables.add(variableObject);
		}
		JsonObject result = new JsonObject();
		result.add("variables", variables);
		return success(result);
	}

	private AiToolResult takeSnapshot(@Nullable String expression, @Nullable Integer maxWidth, @Nullable Integer maxHeight) throws IOException {
		int maxImageWidth = maxWidth != null ? maxWidth : Integer.MAX_VALUE;
		int maxImageHeight = maxHeight != null ? maxHeight : Integer.MAX_VALUE;
		if (maxImageWidth < 1 || maxImageHeight < 1) {
			return AiToolResult.error("maxWidth and maxHeight must be positive");
		}
		Object target;
		try {
			target = getTarget(expression);
		} catch (ParseException e) {
			return parseError(e);
		}
		BufferedImage snapshot;
		try {
			snapshot = createSnapshot(target);
		} catch (SnapshotException e) {
			return AiToolResult.error(e.getMessage() + (e.isTooLarge()
				? ". Take a snapshot of a smaller component instead, e.g., of the viewport of a scroll pane."
				: ""));
		}
		if (snapshot == null) {
			String type = target == null ? "null" : target.getClass().getName();
			return AiToolResult.error("Cannot take a snapshot of " + type + ". Supported are windows, Swing components (JComponent), images and icons.");
		}
		int originalWidth = snapshot.getWidth();
		int originalHeight = snapshot.getHeight();
		double scale = Math.min(1.0, Math.min((double) maxImageWidth / originalWidth, (double) maxImageHeight / originalHeight));
		scale = Math.min(scale, Math.sqrt((double) MAX_SENT_PIXELS / ((long) originalWidth * originalHeight)));
		BufferedImage image = scale < 1.0 ? scale(snapshot, scale) : snapshot;

		ByteArrayOutputStream pngData = new ByteArrayOutputStream();
		ImageIO.write(image, "png", pngData);

		// the agent knows what it took a snapshot of: the class suffices
		JsonObject result = new JsonObject();
		result.addProperty("class", target.getClass().getName());
		result.addProperty("originalWidth", originalWidth);
		result.addProperty("originalHeight", originalHeight);
		// the agent's environment may scale the image down again, so a fixed factor would be wrong
		result.addProperty("note", "To map a position (x, y) in the image you see to the original, use "
			+ "x_original = x / width_seen * originalWidth and y_original = y / height_seen * originalHeight.");
		if (target instanceof Component && !((Component) target).isShowing()) {
			result.addProperty("showing", false);
		}
		return AiToolResult.successWithImage(GSON.toJson(result), pngData.toByteArray(), "image/png");
	}

	/**
	 * @return the snapshot or {@code null} if no snapshot can be taken of objects of this type
	 * @throws SnapshotException if the size of the snapshot is not positive or too large (see {@link Snapshots#DEFAULT_MAX_PIXELS})
	 */
	@Nullable
	private static BufferedImage createSnapshot(@Nullable Object object) {
		if (object instanceof Window) {
			return Snapshots.takeSnapshot((Window) object, Snapshots.DEFAULT_MAX_PIXELS);
		}
		if (object instanceof JComponent) {
			return Snapshots.takeSnapshot((JComponent) object, Snapshots.DEFAULT_MAX_PIXELS);
		}
		if (object instanceof Image) {
			return Snapshots.takeSnapshot((Image) object, Snapshots.DEFAULT_MAX_PIXELS);
		}
		if (object instanceof Icon) {
			return Snapshots.takeSnapshot((Icon) object, Snapshots.DEFAULT_MAX_PIXELS);
		}
		return null;
	}

	/**
	 * Scales the image down with area averaging, which keeps texts readable
	 */
	private static BufferedImage scale(BufferedImage image, double scale) {
		int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
		int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
		Image scaledImage = image.getScaledInstance(width, height, Image.SCALE_AREA_AVERAGING);
		BufferedImage result = new BufferedImage(width, height, image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
		Graphics2D g = result.createGraphics();
		try {
			g.drawImage(scaledImage, 0, 0, null);
		} finally {
			g.dispose();
		}
		return result;
	}

	private AiToolResult deleteVariable(String name) {
		return agentContext.delete(name)
			? AiToolResult.success("Variable '" + name + "' has been deleted")
			: AiToolResult.error("There is no variable '" + name + "'");
	}

	private JsonObject describeObject(@Nullable Object object) {
		return describeObject(object, MAX_DISPLAY_TEXT_LENGTH);
	}

	/**
	 * The identity hash code is not listed separately: The display text usually contains it.
	 */
	private JsonObject describeObject(@Nullable Object object, int maxDisplayTextLength) {
		JsonObject description = new JsonObject();
		if (object == null) {
			description.add("class", JsonNull.INSTANCE);
			description.addProperty("displayText", "null");
			return description;
		}
		description.addProperty("class", object.getClass().getName());
		description.addProperty("displayText", getDisplayText(object, maxDisplayTextLength));
		return description;
	}

	private String getDisplayText(@Nullable Object object) {
		return getDisplayText(object, MAX_DISPLAY_TEXT_LENGTH);
	}

	private String getDisplayText(@Nullable Object object, int maxLength) {
		String displayText;
		try {
			displayText = context.getDisplayText(object);
		} catch (Throwable t) {
			displayText = "<cannot determine display text: " + t + ">";
		}
		if (displayText == null) {
			return "null";
		}
		return displayText.length() <= maxLength
			? displayText
			: displayText.substring(0, maxLength) + "... (truncated)";
	}

	private AiToolResult success(JsonElement result) {
		return AiToolResult.success(GSON.toJson(result));
	}

	private static AiToolResult parseError(ParseException e) {
		StringBuilder message = new StringBuilder("Error evaluating expression: ").append(e.getMessage());
		String expression = e.getExpression();
		int position = e.getPosition();
		if (expression != null && position >= 0 && position <= expression.length()) {
			message.append("\nPosition ").append(position).append(": ")
				.append(expression, 0, position).append(" <here> ").append(expression.substring(position));
		}
		Throwable cause = e.getCause();
		if (cause != null) {
			message.append("\nCause: ").append(cause);
		}
		return AiToolResult.error(message.toString());
	}

	private static String getRequiredString(JsonObject arguments, String name) {
		String value = getString(arguments, name);
		if (value == null) {
			throw new IllegalArgumentException("Missing argument '" + name + "'");
		}
		return value;
	}
}
