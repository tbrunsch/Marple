package dd.kms.marple;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import dd.kms.marple.api.DebugSupport;
import dd.kms.marple.api.DirectoryCompletionExtensionUI;
import dd.kms.marple.api.ObjectInspectionFramework;
import dd.kms.marple.api.aiagent.AiAgentViewUI;
import dd.kms.marple.api.aiagent.claude.ClaudeCodeAgentFactoryBuilder;
import dd.kms.marple.api.evaluator.ExpressionEvaluator;
import dd.kms.marple.api.evaluator.Variable;
import dd.kms.marple.api.settings.InspectionSettings;
import dd.kms.marple.api.settings.actions.CustomAction;
import dd.kms.marple.api.settings.actions.CustomActionSettings;
import dd.kms.marple.api.settings.evaluation.EvaluationSettings;
import dd.kms.marple.api.settings.evaluation.EvaluationSettingsBuilder;
import dd.kms.marple.api.settings.evaluation.NamedObject;
import dd.kms.marple.api.settings.keys.KeyRepresentation;
import dd.kms.marple.api.settings.visual.VisualSettings;
import dd.kms.marple.api.settings.visual.VisualSettingsBuilder;
import dd.kms.zenodot.api.CustomHierarchyParserExtension;
import dd.kms.zenodot.api.DirectoryCompletionExtension.CompletionTarget;
import dd.kms.zenodot.api.common.AccessModifier;
import dd.kms.zenodot.api.common.Nullable;
import dd.kms.zenodot.api.settings.ObjectTreeNode;
import dd.kms.zenodot.api.settings.ParserSettings;
import dd.kms.zenodot.api.settings.ParserSettingsBuilder;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class TestUtils
{
	private static final String	PREFERENCES_FOLDER		= "Marple";
	private static final String	PREFERENCES_FILE_NAME	= "Settings.xml";

	static void setupInspectionFramework(JFrame testFrame) throws ClassNotFoundException {
		Variable variable1 = Variable.create("testFrame", JFrame.class, testFrame, true, false);
		Variable variable2 = Variable.create("testData", TestData.class, new TestData(), true, true);

		String importPackage1 = "javax.swing";
		String importPackage2 = "dd.kms.marple";
		String importPackage3 = DebugSupport.class.getPackage().getName();

		String importClass1 = "com.google.common.collect.ImmutableList";
		String importClass2 = "com.google.common.collect.ImmutableSet";

		ParserSettingsBuilder parserSettingsBuilder = ParserSettingsBuilder.create();

		ObjectTreeNode customHierarchyRoot = new FileNode(new File(System.getProperty("user.home")));
		CustomHierarchyParserExtension customHierarchyParserExtension = CustomHierarchyParserExtension.create(customHierarchyRoot);

		ParserSettings parserSettings = customHierarchyParserExtension.configure(parserSettingsBuilder)
			.minimumFieldAccessModifier(AccessModifier.PRIVATE)
			.minimumMethodAccessModifier(AccessModifier.PUBLIC)
			.importPackages(ImmutableSet.of(importPackage1, importPackage2, importPackage3))
			.importClassesByName(ImmutableSet.of(importClass1, importClass2))
			.considerAllClassesForClassCompletions(true)
			.build();

		EvaluationSettingsBuilder evaluationSettingsBuilder = EvaluationSettingsBuilder.create()
			.suggestExpressionToEvaluate(DefaultMutableTreeNode.class, "this.getUserObject()")
			.addRelatedObjectsProvider(JTable.class, table ->
				Arrays.asList(
					new NamedObject("Model", table.getModel()),
					new NamedObject("Column model", table.getColumnModel()),
					new NamedObject("Cell editor", table.getCellEditor()),
					new NamedObject("Cell selection enabled", table.getCellSelectionEnabled()),
					new NamedObject("Num rows", table.getRowHeight())
				)
			)
			.addRelatedObjectsProvider(DefaultMutableTreeNode.class, node -> Collections.singletonList(new NamedObject("Root", node.getRoot())));

		String workingDir = System.getProperty("user.dir");
		String userHome = System.getProperty("user.home");
		List<String> favoriteUris = new ArrayList<>();
		try {
			favoriteUris.add(Paths.get(workingDir).toUri().toString());
		} catch (Exception e) {
			/* ignore this URI */
		}
		try {
			favoriteUris.add(Paths.get(userHome).toUri().toString());
		} catch (Exception e) {
			/* ignore this URI */
		}
		DirectoryCompletionExtensionUI.create()
			.setCompletionTargets(ImmutableList.of(CompletionTarget.FILE_CREATION, CompletionTarget.PATH_CREATION, CompletionTarget.PATH_RESOLUTION, CompletionTarget.URI_CREATION))
			.setFavoritePaths(ImmutableList.of(workingDir, userHome))
			.setFavoriteUris(favoriteUris)
			.setCacheFileSystemAccess(true)
			.setFileSystemAccessCacheTimeMs(3000)
			.register(evaluationSettingsBuilder);
		EvaluationSettings evaluationSettings = evaluationSettingsBuilder.build();

		CustomAction triggerBreakpointAction = CustomAction.create(
			"Trigger breakpoint",
			DebugSupport.class.getSimpleName() + ".triggerBreakpoint(this)",
			Object.class,
			new KeyRepresentation(KeyEvent.CTRL_MASK | KeyEvent.SHIFT_MASK, KeyEvent.VK_B)
		);
		CustomActionSettings customActionSettings = CustomActionSettings.of(triggerBreakpointAction);

		Path preferencesFile = suggestPreferencesFile();

		VisualSettingsBuilder visualSettingsBuilder = ObjectInspectionFramework.createVisualSettingsBuilder();

		AiAgentViewUI.create(() -> ClaudeCodeAgentFactoryBuilder.create(findRepositoryRoot()).build())
			.systemPromptAddition("The inspected application is Marple's test application (module marple-tests).")
			.variableDescription("testFrame", "The main window of the test application")
			.variableDescription("testData", "Object with fields and methods of all kinds of types and modifiers for testing Marple's inspection features")
			.register(visualSettingsBuilder);

		VisualSettings visualSettings = visualSettingsBuilder
			.listView(String.class, s -> new AbstractList<Object>() {
				@Override
				public int size() {
					return s.length();
				}

				@Override
				public Object get(int index) {
					return s.charAt(index);
				}
			}, false)
			.build();

		InspectionSettings inspectionSettings = ObjectInspectionFramework.createInspectionSettingsBuilder()
			.visualSettings(visualSettings)
			.evaluationSettings(evaluationSettings)
			.customActionSettings(customActionSettings)
			.preferencesFile(preferencesFile)
			.build();
		ExpressionEvaluator evaluator = inspectionSettings.getEvaluator();
		evaluator.setParserSettings(parserSettings);
		evaluator.setVariables(ImmutableList.of(variable1, variable2));

		CompletableFuture.runAsync(ObjectInspectionFramework::preloadClasses);
		ObjectInspectionFramework.register(inspectionSettings);

		DebugSupport.SLOTS[0] = "Use these slots for data exchange between Marple and your debugger.";
		DebugSupport.SLOTS[1] = 42;

		DebugSupport.setSlotValue("demo",			"Yes!");
		DebugSupport.setSlotValue("variableImport",	42);
		DebugSupport.setSlotValue("successful",		1.41);
		DebugSupport.setSlotValue("expectedValues",	Arrays.asList("Yes!", 42, 1.41));
	}

	/**
	 * Determines the root directory of the Marple repository by walking up from the location
	 * this class has been loaded from (e.g., ".../marple-tests/target/test-classes"). This only
	 * works when started from the IDE or from Maven.
	 *
	 * @throws IOException if the repository root cannot be found
	 */
	static Path findRepositoryRoot() throws IOException {
		Path location;
		try {
			location = Paths.get(TestUtils.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		} catch (Exception e) {
			throw new IOException("Cannot find the Marple repository root: The location of the test classes cannot be determined", e);
		}
		for (Path directory = location; directory != null; directory = directory.getParent()) {
			if (Files.isDirectory(directory.resolve("marple")) && Files.isDirectory(directory.resolve("marple-tests"))) {
				return directory;
			}
		}
		throw new IOException("Cannot find the Marple repository root (searched upwards from '" + location + "')");
	}

	private static Path suggestPreferencesFile() {
		File rootDirectory = suggestPreferencesRootDirectory();
		if (rootDirectory == null) {
			return null;
		}
		File preferencesFolder = new File(rootDirectory, PREFERENCES_FOLDER);
		if (preferencesFolder.exists() && !preferencesFolder.isDirectory()) {
			return null;
		}
		try {
			preferencesFolder.mkdir();
		} catch (Throwable t) {
			return null;
		}
		return new File(preferencesFolder, PREFERENCES_FILE_NAME).toPath();
	}

	private static File suggestPreferencesRootDirectory() {
		return suggestPreferencesRootDirectoryPaths()
			.map(File::new)
			.filter(File::exists)
			.findFirst().orElse(null);
	}

	private static Stream<String> suggestPreferencesRootDirectoryPaths() {
		String localAppDataDirectory = System.getenv("LOCALAPPDATA");
		String homeDirectory = System.getProperty("user.home");
		return Stream.of(localAppDataDirectory, homeDirectory).filter(Objects::nonNull);
	}

	private static class FileNode implements ObjectTreeNode
	{
		private final File file;

		private List<FileNode> children	= null;

		FileNode(File file) {
			this.file = file;
		}

		@Override
		public String getName() {
			return getFile().getName();
		}

		@Override
		public Iterable<? extends ObjectTreeNode> getChildNodes() {
			if (children == null) {
				children = createChildren();
			}
			return children;
		}

		@Override
		@Nullable
		public Object getUserObject() {
			return file;
		}

		private File getFile() {
			return file;
		}

		private List<FileNode> createChildren() {
			if (!file.isDirectory()) {
				return ImmutableList.of();
			}
			File[] files = file.listFiles();
			if (files == null) {
				return ImmutableList.of();
			}
			ImmutableList.Builder<FileNode> builder = ImmutableList.builder();
			for (boolean isDirectory : new boolean[]{ true, false }) {
				builder.addAll(Arrays.stream(files)
					.filter(file -> file.isDirectory() == isDirectory)
					.map(FileNode::new)
					.collect(Collectors.toList()));
			}
			return builder.build();
		}
	}
}
