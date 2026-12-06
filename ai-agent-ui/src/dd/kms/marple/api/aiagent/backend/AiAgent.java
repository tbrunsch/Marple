package dd.kms.marple.api.aiagent.backend;

import dd.kms.zenodot.api.common.Nullable;

import java.io.IOException;

/**
 * Agent-neutral interface of an AI agent.<br>
 * <br>
 * Threading: {@link #sendRequest(String, AiAgentListener)} is called outside the event dispatch thread. All other
 * methods are called on the event dispatch thread, possibly while a request is running. Hence, implementations
 * must be thread-safe, and these methods must not block for a long time.
 */
public interface AiAgent
{
	/**
	 * Sends a request to the agent and blocks until the agent has answered. The agent is started
	 * lazily on the first request. The listener is informed about the progress.
	 *
	 * @return the agent's final answer (Markdown)
	 */
	String sendRequest(String message, AiAgentListener listener) throws IOException;

	/**
	 * Cancels a running request. The method {@link #sendRequest(String, AiAgentListener)} then
	 * throws an exception. The agent must remain usable for further requests.
	 */
	void cancelRequest();

	/**
	 * Returns an opaque state that allows a new agent to continue the current conversation
	 * (see {@link AiAgentFactory#createAgent(AiAgentEnvironment, Object)}) or {@code null}
	 * if this is not supported or if there is no conversation yet. This method must be cheap.
	 */
	@Nullable
	Object getResumeState();

	/**
	 * Terminates the agent and releases all resources it holds (e.g., an agent process or temporary
	 * files). The agent cannot be used anymore afterwards.
	 * <ul>
	 *     <li>Must not throw exceptions. Failures while releasing resources should be ignored.</li>
	 *     <li>Must be idempotent: Calling it several times has the same effect as calling it once.</li>
	 *     <li>May be called while a request is running. Then {@link #sendRequest(String, AiAgentListener)}
	 *     must terminate with an exception.</li>
	 *     <li>May be called before a request that has already been triggered in another thread reaches the agent.
	 *     Then {@link #sendRequest(String, AiAgentListener)} must throw an exception without doing anything.</li>
	 *     <li>Must not block for a long time. Graceful termination of external processes should be
	 *     done asynchronously.</li>
	 * </ul>
	 */
	void close();
}
