package dd.kms.marple;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import dd.kms.marple.api.InspectionContext;
import dd.kms.marple.api.ObjectInspectionFramework;
import dd.kms.marple.api.aiagent.AiAgentViewUI;
import dd.kms.marple.api.aiagent.backend.AiTool;
import dd.kms.marple.api.aiagent.backend.AiToolResult;
import dd.kms.marple.api.aiagent.backend.McpEndpoint;
import dd.kms.marple.api.settings.InspectionSettings;
import dd.kms.marple.impl.InspectionContextImpl;
import dd.kms.marple.impl.aiagent.AgentContext;
import dd.kms.marple.impl.aiagent.mcp.MarpleTools;
import dd.kms.marple.impl.aiagent.mcp.McpServer;
import dd.kms.zenodot.api.common.Nullable;

import javax.swing.*;
import java.awt.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

/**
 * Starts the MCP server of the AI view with a label of the test frame as "this" and a tool created by an example
 * of a tool factory registered by the user, sends some requests to it and prints the responses. Afterwards, the server keeps running (until the test frame is closed),
 * so it can be tested manually, e.g., with curl:
 * <pre>
 * curl -s -X POST -H "Authorization: Bearer &lt;token&gt;" -H "Content-Type: application/json" \
 *      -d "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}" &lt;url&gt;
 * </pre>
 */
public class McpServerManualTest
{
	/**
	 * Example of a tool factory registered via {@link AiAgentViewUI#tool(Function)}: The tool is only offered if
	 * "this" is a label.
	 */
	private static final Function<Object, AiTool>	USER_TOOL_FACTORY	= thisValue -> thisValue instanceof JLabel
		? AiTool.builder("get_label_text", "Returns the text of \"this\", which is a label.", args -> AiToolResult.success(((JLabel) thisValue).getText()))
			.runInEventDispatchThread(true)
			.build()
		: null;

	public static void main(String[] args) throws Exception {
		TestFrame testFrame = new TestFrame();
		SwingUtilities.invokeAndWait(() -> {
			testFrame.pack();
			testFrame.setVisible(true);
		});
		JLabel thisValue = findFirstLabel(testFrame);

		InspectionSettings settings = ObjectInspectionFramework.createInspectionSettingsBuilder().build();
		InspectionContext context = new InspectionContextImpl(settings);
		List<AiTool> tools = ImmutableList.<AiTool>builder()
			.addAll(new MarpleTools(context, thisValue, new AgentContext(context.getEvaluator()), ImmutableMap.of()).createTools())
			.add(USER_TOOL_FACTORY.apply(thisValue))
			.build();
		McpServer server = McpServer.start(tools);
		McpEndpoint endpoint = server.getEndpoint();
		testFrame.addWindowListener(new java.awt.event.WindowAdapter() {
			@Override
			public void windowClosed(java.awt.event.WindowEvent e) {
				server.stop();
			}
		});

		System.out.println("URL:   " + endpoint.getUrl());
		System.out.println("Token: " + endpoint.getBearerToken());
		System.out.println();

		print("Without token (expected: 401)", post(endpoint.getUrl(), null, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}"));
		String token = endpoint.getBearerToken();
		print("initialize", post(endpoint.getUrl(), token, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"1\"}}}"));
		print("notifications/initialized (expected: 202)", post(endpoint.getUrl(), token, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
		print("tools/list", post(endpoint.getUrl(), token, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}"));
		print("get_object_info", callTool(endpoint, "get_object_info", "{}"));
		print("get_component_hierarchy", callTool(endpoint, "get_component_hierarchy", "{}"));
		print("evaluate_expression", callTool(endpoint, "evaluate_expression", "{\"expression\":\"getText()\",\"variableName\":\"labelText\"}"));
		print("evaluate_expression (parse error)", callTool(endpoint, "evaluate_expression", "{\"expression\":\"getTxt()\"}"));
		print("list_variables", callTool(endpoint, "list_variables", "{}"));
		print("delete_variable", callTool(endpoint, "delete_variable", "{\"name\":\"labelText\"}"));
		print("get_fields", callTool(endpoint, "get_fields", "{\"expression\":\"getParent()\"}"));
		print("get_label_text (tool created by the user's factory)", callTool(endpoint, "get_label_text", "{}"));
		printDuplicateToolCheck(server, thisValue);
		System.out.println("The server keeps running until the test frame is closed.");
	}

	private static void printDuplicateToolCheck(McpServer server, Object thisValue) {
		System.out.println("=== duplicate tool (expected: IllegalArgumentException) ===");
		try {
			server.addTool(USER_TOOL_FACTORY.apply(thisValue));
			System.out.println("get_label_text: accepted");
		} catch (IllegalArgumentException e) {
			System.out.println("get_label_text: " + e);
		}
		System.out.println();
	}

	private static String callTool(McpEndpoint endpoint, String toolName, String arguments) throws IOException {
		String request = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"" + toolName + "\",\"arguments\":" + arguments + "}}";
		return post(endpoint.getUrl(), endpoint.getBearerToken(), request);
	}

	private static String post(String url, @Nullable String token, String body) throws IOException {
		HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
		connection.setRequestMethod("POST");
		connection.setDoOutput(true);
		connection.setRequestProperty("Content-Type", "application/json");
		connection.setRequestProperty("Accept", "application/json, text/event-stream");
		if (token != null) {
			connection.setRequestProperty("Authorization", "Bearer " + token);
		}
		try (OutputStream stream = connection.getOutputStream()) {
			stream.write(body.getBytes(StandardCharsets.UTF_8));
		}
		int status = connection.getResponseCode();
		InputStream responseStream = status < 400 ? connection.getInputStream() : connection.getErrorStream();
		String response = responseStream == null ? "" : readAll(responseStream);
		return "HTTP " + status + (response.isEmpty() ? "" : "\n" + response);
	}

	private static String readAll(InputStream stream) throws IOException {
		try (InputStream in = stream) {
			ByteArrayOutputStream buffer = new ByteArrayOutputStream();
			byte[] chunk = new byte[8192];
			int numBytes;
			while ((numBytes = in.read(chunk)) >= 0) {
				buffer.write(chunk, 0, numBytes);
			}
			return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
		}
	}

	private static void print(String title, String response) {
		System.out.println("=== " + title + " ===");
		System.out.println(response);
		System.out.println();
	}

	private static JLabel findFirstLabel(Container container) {
		for (Component component : container.getComponents()) {
			if (component instanceof JLabel) {
				return (JLabel) component;
			}
			if (component instanceof Container) {
				JLabel label = findFirstLabel((Container) component);
				if (label != null) {
					return label;
				}
			}
		}
		return null;
	}
}
