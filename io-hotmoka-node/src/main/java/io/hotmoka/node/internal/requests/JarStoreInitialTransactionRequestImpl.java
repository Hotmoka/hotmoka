/*
Copyright 2021 Fausto Spoto

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
*/

package io.hotmoka.node.internal.requests;

import java.io.IOException;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.stream.Stream;

import io.hotmoka.annotations.Immutable;
import io.hotmoka.crypto.Base64;
import io.hotmoka.exceptions.ExceptionSupplierFromMessage;
import io.hotmoka.exceptions.Objects;
import io.hotmoka.marshalling.api.MarshallingContext;
import io.hotmoka.marshalling.api.UnmarshallingContext;
import io.hotmoka.node.TransactionReferences;
import io.hotmoka.node.api.requests.JarStoreInitialTransactionRequest;
import io.hotmoka.node.api.responses.JarStoreInitialTransactionResponse;
import io.hotmoka.node.api.transactions.TransactionReference;
import io.hotmoka.node.internal.json.TransactionRequestJson;
import io.hotmoka.websockets.beans.api.InconsistentJsonException;

/**
 * Implementation of a request for a transaction that installs a jar in a yet non-initialized node.
 * Verification for the jar is more permissive than for the normal installation of jars.
 * This request might also be executed after the node has been initialized, but only
 * under specific conditions that are specified by the consensus rules of the node.
 * For instance, it might be executed to replace the Takamaka code jar of the node
 * if a given block height has been reached.
 */
@Immutable
public class JarStoreInitialTransactionRequestImpl extends TransactionRequestImpl<JarStoreInitialTransactionResponse> implements JarStoreInitialTransactionRequest {
	final static byte SELECTOR = 1;

	/**
	 * This selector is used for requests that include extra optional parameters such as the
	 * fact that the jar must be installed as Takamaka code.
	 */
	final static byte SELECTOR_EXTENDED = 0;

	/**
	 * The bytes of the jar to install.
	 */
	private final byte[] jar;

	/**
	 * The dependencies of the jar, already installed in blockchain
	 */
	private final TransactionReference[] dependencies;

	/**
	 * True if and only if the installed jar must be set as Takamaka code.
	 */
	private final boolean setAsTakamakaCode;

	/**
	 * A value used to distinguish requests with the same parameters.
	 */
	private final BigInteger nonce;

	/**
	 * Builds the transaction request. It can only be executed before the initialization of the node.
	 * 
	 * @param setAsTakamakaCode true if and only if the installed jar must be set as Takamaka code
	 * @param nonce a value used to distinguish requests with the same parameters
	 * @param jar the bytes of the jar to install
	 * @param dependencies the dependencies of the jar, already installed in blockchain
	 */
	public JarStoreInitialTransactionRequestImpl(boolean setAsTakamakaCode, BigInteger nonce, byte[] jar, TransactionReference[] dependencies) {
		this(
			setAsTakamakaCode,
			Objects.requireNonNull(nonce, "nonce cannot be null", IllegalArgumentException::new),
			Objects.requireNonNull(jar, "jar cannot be null", IllegalArgumentException::new).clone(),
			Objects.requireNonNull(dependencies, "dependencies cannot be null", IllegalArgumentException::new).clone(),
			IllegalArgumentException::new
		);
	}

	/**
	 * Unmarshals a transaction request from the given context. The selector has been already unmarshalled.
	 * 
	 * @param afterInitialization true if and only if the request is sent after the initialization of the node
	 * @param context the unmarshalling context
	 * @throws IOException if the request could not be unmarshalled
	 */
	public JarStoreInitialTransactionRequestImpl(boolean expanded, UnmarshallingContext context) throws IOException {
		this(
			expanded ? context.readBoolean() : false,
			expanded ? context.readBigInteger() : BigInteger.ZERO,
			context.readLengthAndBytes("jar length mismatch in request"),
			context.readLengthAndArray(TransactionReferences::from, TransactionReference[]::new),
			IOException::new
		);
	}

	/**
	 * Builds a transaction request from its JSON representation.
	 * 
	 * @param json the JSON representation
	 * @throws InconsistentJsonException if {@code json} is inconsistent
	 */
	public JarStoreInitialTransactionRequestImpl(TransactionRequestJson json) throws InconsistentJsonException {
		this(
			json.jarShouldBeSetAsTakamakaCode() == null ? false : json.jarShouldBeSetAsTakamakaCode(), // this information is optional
			json.getNonce() == null ? BigInteger.ZERO : json.getNonce(), // this information is optional
			Base64.fromBase64String(Objects.requireNonNull(json.getJar(), "jar cannot be null", InconsistentJsonException::new), InconsistentJsonException::new),
			convertedDependencies(json),
			InconsistentJsonException::new
		);
	}

	/**
	 * Builds the transaction request.
	 * 
	 * @param <E> the type of the exception thrown if some argument passed to this constructor is illegal
	 * @param setAsTakamakaCode true if and only the installed jar must be set as Takamaka code
	 * @param jar the bytes of the jar to install
	 * @param dependencies the dependencies of the jar, already installed in blockchain
	 * @param onIllegalArgs the creator of the exception thrown if some argument passed to this constructor is illegal
	 * @throws E if some argument passed to this constructor is illegal
	 */
	private <E extends Exception> JarStoreInitialTransactionRequestImpl(boolean setAsTakamakaCode, BigInteger nonce, byte[] jar, TransactionReference[] dependencies, ExceptionSupplierFromMessage<? extends E> onIllegalArgs) throws E {
		this.setAsTakamakaCode = setAsTakamakaCode;
		this.nonce = nonce;
		this.jar = jar;
		this.dependencies = dependencies;

		for (var dependency: dependencies)
			Objects.requireNonNull(dependency, "dependencies cannot hold null elements", onIllegalArgs);
	}

	private static TransactionReference[] convertedDependencies(TransactionRequestJson json) throws InconsistentJsonException {
		var dependencies = json.getDependencies().toArray(TransactionReferences.Json[]::new);
		var result = new TransactionReference[dependencies.length];
		for (int pos = 0; pos < result.length; pos++)
			result[pos] = Objects.requireNonNull(dependencies[pos], "dependencies cannot hold null elements", InconsistentJsonException::new).unmap();

		return result;
	}

	@Override
	public final BigInteger getNonce() {
		return nonce;
	}

	@Override
	public final byte[] getJar() {
		return jar.clone();
	}

	@Override
	public final int getJarLength() {
		return jar.length;
	}

	@Override
	public final Stream<TransactionReference> getDependencies() {
		return Stream.of(dependencies);
	}

	@Override
	public final int getNumberOfDependencies() {
		return dependencies.length;
	}

	@Override
	public boolean jarShouldBeSetAsTakamakaCode() {
		return setAsTakamakaCode;
	}

	@Override
	public String toString() {
		var sb = new StringBuilder();
        for (byte b: jar)
            sb.append(String.format("%02x", b));

        return getClass().getSimpleName() + ":\n"
        	+ "  setAsTakamakaCode: " + setAsTakamakaCode + "\n"
        	+ "  nonce: " + nonce + "\n"
        	+ "  dependencies: " + Arrays.toString(dependencies) + "\n"
			+ "  jar: " + sb;
	}

	@Override
	public boolean equals(Object other) {
		if (other instanceof JarStoreInitialTransactionRequestImpl jsitri) // optimization
			return nonce.equals(jsitri.nonce)
					&& Arrays.equals(dependencies, jsitri.dependencies)
					&& Arrays.equals(jar, jsitri.jar)
					&& setAsTakamakaCode == jsitri.setAsTakamakaCode;
		else
			return other instanceof JarStoreInitialTransactionRequest jsitr &&
					nonce.equals(jsitr.getNonce()) &&
					Arrays.equals(dependencies, jsitr.getDependencies().toArray(TransactionReference[]::new)) &&
					Arrays.equals(jar, jsitr.getJar()) &&
					setAsTakamakaCode == jsitr.jarShouldBeSetAsTakamakaCode();
	}

	@Override
	public int hashCode() {
		return nonce.hashCode() ^ Arrays.hashCode(jar) ^ Arrays.deepHashCode(dependencies);
	}

	@Override
	public void into(MarshallingContext context) throws IOException {
		boolean extended = setAsTakamakaCode || nonce.signum() != 0;
		context.writeByte(extended ? SELECTOR_EXTENDED : SELECTOR);
		if (extended) {
			context.writeBoolean(setAsTakamakaCode);
			context.writeBigInteger(nonce);
		}
		context.writeLengthAndBytes(jar);
		context.writeLengthAndArray(dependencies);
	}
}