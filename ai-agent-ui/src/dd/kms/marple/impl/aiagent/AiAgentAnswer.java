package dd.kms.marple.impl.aiagent;

import com.google.common.collect.ImmutableList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An answer of the agent, split into its text and the follow-up messages the agent suggests at its end. If the user
 * has enabled suggestions, then the message contains the line {@link #SUGGESTIONS_REQUEST_LINE}, and the system
 * prompt tells the agent to end its answer with lines that start with {@link #SUGGESTION_PREFIX}. These lines are
 * removed from the text and shown as links.
 */
class AiAgentAnswer
{
	static final String			SUGGESTIONS_REQUEST_LINE	= "[suggestions: on]";
	private static final String	SUGGESTION_PREFIX			= ">>";

	private final String		text;
	private final List<String>	suggestions;

	private AiAgentAnswer(String text, List<String> suggestions) {
		this.text = text;
		this.suggestions = ImmutableList.copyOf(suggestions);
	}

	/**
	 * Treats the trailing lines starting with {@link #SUGGESTION_PREFIX} as suggestions. Lines with this prefix
	 * elsewhere in the answer remain part of the text.
	 */
	static AiAgentAnswer parse(String answer) {
		String[] lines = answer.split("\\R", -1);
		int end = lines.length;
		List<String> suggestions = new ArrayList<>();
		while (end > 0) {
			String line = lines[end - 1].trim();
			if (line.startsWith(SUGGESTION_PREFIX)) {
				String suggestion = line.substring(SUGGESTION_PREFIX.length()).trim();
				if (!suggestion.isEmpty()) {
					suggestions.add(suggestion);
				}
			} else if (!line.isEmpty()) {
				break;
			}
			end--;
		}
		Collections.reverse(suggestions);
		String text = String.join("\n", ImmutableList.copyOf(lines).subList(0, end)).trim();
		return new AiAgentAnswer(text, suggestions);
	}

	String getText() {
		return text;
	}

	List<String> getSuggestions() {
		return suggestions;
	}
}
