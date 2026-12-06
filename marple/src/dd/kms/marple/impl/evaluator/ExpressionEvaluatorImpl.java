package dd.kms.marple.impl.evaluator;

import dd.kms.marple.api.InspectionContext;
import dd.kms.marple.api.evaluator.ExpressionEvaluator;
import dd.kms.marple.api.evaluator.StringHistory;
import dd.kms.marple.api.evaluator.Variable;
import dd.kms.marple.impl.gui.common.WindowManager;
import dd.kms.marple.impl.gui.evaluator.EvaluationFrame;
import dd.kms.zenodot.api.ParseException;
import dd.kms.zenodot.api.Parsers;
import dd.kms.zenodot.api.Variables;
import dd.kms.zenodot.api.common.Nullable;
import dd.kms.zenodot.api.settings.ParserSettings;
import dd.kms.zenodot.api.settings.ParserSettingsBuilder;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class ExpressionEvaluatorImpl implements ExpressionEvaluator
{
	private ParserSettings					parserSettings		= ParserSettingsBuilder.create().build();
	private final List<DisposableVariable>	variables			= new ArrayList<>();
	private final StringHistory				expressionHistory	= new StringHistoryImpl();
	private InspectionContext				context;

	public void setInspectionContext(InspectionContext context) {
		this.context = context;
	}

	@Override
	public ParserSettings getParserSettings() {
		return parserSettings;
	}

	@Override
	public void setParserSettings(ParserSettings parserSettings) {
		this.parserSettings = parserSettings;
	}

	@Override
	public List<Variable> getVariables() {
		List<Variable> variables = new ArrayList<>(this.variables.size());
		Iterator<DisposableVariable> iter = this.variables.iterator();
		while (iter.hasNext()) {
			DisposableVariable variable = iter.next();
			DefaultVariable variableSnapshot = new DefaultVariable(variable.getName(), variable.getType(), variable.getValue(), variable.isFinal(), variable.isUseHardReference());
			if (variable.isGarbageCollected()) {
				iter.remove();
			} else {
				variables.add(variableSnapshot);
			}
		}
		return variables;
	}

	@Override
	public void setVariables(List<Variable> variables) {
		this.variables.clear();
		for (Variable variable : variables) {
			DisposableVariable disposableVariable = new DisposableVariable(variable.getName(), variable.getType(), variable.getValue(), variable.isFinal(), variable.isUseHardReference());
			this.variables.add(disposableVariable);
		}
	}

	@Override
	public void addVariable(Variable variable) {
		DisposableVariable disposableVariable = new DisposableVariable(variable.getName(), variable.getType(), variable.getValue(), variable.isFinal(), variable.isUseHardReference());
		for (int i = 0; i < variables.size(); i++) {
			if (variables.get(i).getName().equals(variable.getName())) {
				variables.set(i, disposableVariable);
				return;
			}
		}
		variables.add(disposableVariable);
	}

	@Override
	public boolean removeVariable(String name) {
		return variables.removeIf(variable -> variable.getName().equals(name));
	}

	@Override
	@Nullable
	public Object evaluate(String expression, @Nullable Object thisValue) throws ParseException {
		Variables variableCollection = ExpressionEvaluators.toVariableCollection(getVariables(), false);
		return Parsers.createExpressionParserBuilder(parserSettings)
			.variables(variableCollection)
			.createExpressionParser()
			.evaluate(expression, thisValue);
	}

	@Override
	public void showEvaluationDialog(String expression, int caretPosition, Object thisValue) {
		showEvaluationFrame(expression, caretPosition, thisValue);
	}

	@Override
	public StringHistory getExpressionHistory() {
		return expressionHistory;
	}

	/*
	 * Evaluation Frame Handling
	 */
	private void showEvaluationFrame(String expression, int caretPosition, Object thisValue) {
		EvaluationFrame evaluationFrame = WindowManager.getWindow(ExpressionEvaluator.class, this::createEvaluationFrame);
		evaluationFrame.evaluate(expression, caretPosition, thisValue);
	}

	private EvaluationFrame createEvaluationFrame() {
		EvaluationFrame evaluationFrame = new EvaluationFrame(context);
		evaluationFrame.setPreferredSize(EvaluationFrame.INITIAL_PREFERRED_SIZE);
		return evaluationFrame;
	}
}
