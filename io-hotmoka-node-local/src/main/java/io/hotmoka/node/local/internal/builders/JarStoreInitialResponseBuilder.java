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

package io.hotmoka.node.local.internal.builders;

import java.security.NoSuchAlgorithmException;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

import io.hotmoka.crypto.HashingAlgorithms;
import io.hotmoka.crypto.Hex;
import io.hotmoka.crypto.api.Hasher;
import io.hotmoka.instrumentation.InstrumentedJars;
import io.hotmoka.node.TransactionResponses;
import io.hotmoka.node.api.TransactionRejectedException;
import io.hotmoka.node.api.UnknownReferenceException;
import io.hotmoka.node.api.requests.JarStoreInitialTransactionRequest;
import io.hotmoka.node.api.requests.TransactionRequest;
import io.hotmoka.node.api.responses.JarStoreInitialTransactionResponse;
import io.hotmoka.node.api.transactions.TransactionReference;
import io.hotmoka.node.local.AbstractInitialResponseBuilder;
import io.hotmoka.node.local.HotmokaTransactionException;
import io.hotmoka.node.local.IllegalJarException;
import io.hotmoka.node.local.LocalNodeException;
import io.hotmoka.node.local.UnknownTypeException;
import io.hotmoka.node.local.VerificationException;
import io.hotmoka.node.local.api.ClassLoaderCreationException;
import io.hotmoka.node.local.api.EngineClassLoader;
import io.hotmoka.verification.VerifiedJars;

/**
 * Builds the creator of response for a transaction that installs a jar in the node, during its initialization.
 */
public class JarStoreInitialResponseBuilder extends AbstractInitialResponseBuilder<JarStoreInitialTransactionRequest, JarStoreInitialTransactionResponse> {

	/**
	 * Creates the builder of the response.
	 * 
	 * @param reference the reference to the transaction that is building the response
	 * @param request the request of the transaction
	 * @param environment the execution environment where the response is built
	 */
	public JarStoreInitialResponseBuilder(TransactionReference reference, JarStoreInitialTransactionRequest request, ExecutionEnvironment environment) {
		super(reference, request, environment);
	}

	@Override
	protected EngineClassLoader mkClassLoader() throws ClassLoaderCreationException {
		// we redefine this method, since the class loader must be able to access the
		// jar that is being installed and its dependencies, in order to instrument them
		return new EngineClassLoaderImpl(request.getJar(), request.getDependencies(), environment, consensus);
	}

	private final static Logger LOGGER = Logger.getLogger(JarStoreInitialResponseBuilder.class.getName());

	@Override
	public ResponseCreation<JarStoreInitialTransactionResponse> getResponseCreation() throws TransactionRejectedException, InterruptedException {
		return new ResponseCreator() {

			@Override
			protected JarStoreInitialTransactionResponse body() throws TransactionRejectedException {
				checkConsistency();

				try {
					var verifiedJar = VerifiedJars.of(request.getJar(), classLoader, true, _error -> {}, consensus.skipsVerification(), VerificationException::new, IllegalJarException::new, UnknownTypeException::new);
					byte[] instrumentedJarBytes = InstrumentedJars.of(verifiedJar, consensus.getGasCostModel(), IllegalJarException::new, UnknownTypeException::new).toBytes();
					return TransactionResponses.jarStoreInitial(instrumentedJarBytes, request.getDependencies(), consensus.getVerificationVersion());
				}
				catch (HotmokaTransactionException e) {
					logFailure(Level.SEVERE, e);
					throw new TransactionRejectedException(e);
				}
			}

			protected void checkIfInitialTransactionIsAllowed() throws TransactionRejectedException {
				// the maresia network allows to switch the takamakaCode from version 1.8.1 to version 1.9.0
				// TODO: activate eventually
				//if (specialCasesIfMaresia())
					//return; // it is allowed

				if (specialCasesIfOctopus())
					return; // it is allowed

				super.checkIfInitialTransactionIsAllowed();
			};
		}
		.create();
	}

	/**
	 * Checks if the initial operation is allowed for the Maresia network, even after
	 * the node has been initialized.
	 */
	@SuppressWarnings("unused")
	private boolean specialCasesIfMaresia() {
		var config = environment.getConfig();
		var genesisTime = config.getGenesisTime();

		try {
			if ("maresia".equals(config.getChainId()) &&
					// the creation time of maresia
					"2026-03-21T15:00:25.704730626".equals(genesisTime.toString()) &&
					// no dependencies
					request.getDependencies().count() == 0L &&
					// takamakaCode must have been installed already
					environment.getTakamakaCode().isPresent() &&
					// takamakaCode must be that of Takamaka 1.8.1
					"4af7834f6ce189f404df36e7adf854fc9bebef6d6985dddf42f8100e71a0489e".equals(environment.getTakamakaCode().get().toString()) &&
					// the new jar is that of Takamaka 1.9.0
					"d793c85001a3ca1c907bf7cf6a663aba2ba86a7ce19d083e1e81972e718bfe04".equals(Hex.toHexString(HashingAlgorithms.sha256().getHasher(Function.identity()).hash(request.getJar())))) {
				LOGGER.warning("the special case for the transition of maresia to takamaka v1.9.0 is met");
				return true;
			}
		}
		catch (NoSuchAlgorithmException e) {
			throw new LocalNodeException(e);
		}

		return false;
	}

	/**
	 * Checks if the initial operation is allowed for the Octopus network, even after
	 * the node has been initialized.
	 */
	private boolean specialCasesIfOctopus() { // TODO: remove at the end
		var config = environment.getConfig();
		var genesisTime = config.getGenesisTime();
		LOGGER.info("checking special cases for " + config.getChainId() + " 1: " + genesisTime + " 2: " + environment.getTakamakaCode());

		if ("octopus".equals(config.getChainId()) &&
				// the creation time of octopus
				"2026-12-28T17:05:55.490029793".equals(genesisTime.toString()) &&
				// no dependencies
				request.getDependencies().count() == 0L &&
				// takamakaCode must have been installed already
				environment.getTakamakaCode().isPresent()) {

			TransactionRequest<?> requestThatInstalledTakamakaCode;

			try {
				requestThatInstalledTakamakaCode = environment.getRequest(environment.getTakamakaCode().get());
			}
			catch (UnknownReferenceException e) {
				throw new LocalNodeException(e);
			}

			if (requestThatInstalledTakamakaCode instanceof JarStoreInitialTransactionRequest jsitr) {
				Hasher<byte[]> hasher;

				try {
					hasher = HashingAlgorithms.sha256().getHasher(Function.identity());
				}
				catch (NoSuchAlgorithmException e) {
					throw new LocalNodeException(e);
				}

				LOGGER.warning("hash of previous takamakaCode: " + Hex.toHexString(hasher.hash(jsitr.getJar())));
				LOGGER.warning("hash of new takamakaCode:      " + Hex.toHexString(hasher.hash(request.getJar())));

				if (// the old jar for takamakaCode is that of Takamaka 1.8.1
						"fe4f23a703ab0be8619090a16b038f9df604c02a81f8a7b1e200db0277f5ed6e".equals(Hex.toHexString(hasher.hash(jsitr.getJar()))) &&
						// the new jar is that of Takamaka 1.9.0
						"5ba403fbbb94ee37c27ae34a6e3915f85f3e685a859aec112f942c0128eb0227".equals(Hex.toHexString(hasher.hash(request.getJar())))) {

					LOGGER.warning("the special case for the transition of octopus to takamaka v1.9.0 is met");
					return true;
				}
			}
			else
				throw new LocalNodeException("The takamakaCode jar has been installed with an unexpected request of class " + requestThatInstalledTakamakaCode.getClass().getName());
		}

		return false;
	}
}