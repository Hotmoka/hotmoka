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

package io.hotmoka.helpers.internal;

import java.math.BigInteger;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

import io.hotmoka.helpers.UnexpectedValueException;
import io.hotmoka.helpers.UnexpectedVoidMethodException;
import io.hotmoka.helpers.api.ManifestHelper;
import io.hotmoka.helpers.api.MisbehavingNodeException;
import io.hotmoka.helpers.api.UnexpectedCodeException;
import io.hotmoka.node.MethodSignatures;
import io.hotmoka.node.StorageTypes;
import io.hotmoka.node.StorageValues;
import io.hotmoka.node.TransactionRequests;
import io.hotmoka.node.api.ClosedNodeException;
import io.hotmoka.node.api.CodeExecutionException;
import io.hotmoka.node.api.Node;
import io.hotmoka.node.api.TransactionException;
import io.hotmoka.node.api.TransactionRejectedException;
import io.hotmoka.node.api.UninitializedNodeException;
import io.hotmoka.node.api.UnknownReferenceException;
import io.hotmoka.node.api.signatures.NonVoidMethodSignature;
import io.hotmoka.node.api.transactions.TransactionReference;
import io.hotmoka.node.api.values.StorageReference;
import io.hotmoka.node.api.values.StorageValue;

/**
 * Implementation of an object that helps with the access to the manifest of a node.
 */
public class ManifestHelperImpl implements ManifestHelper {
	private final static BigInteger _100_000 = BigInteger.valueOf(100_000L);
	private final static BigInteger _100_000_000 = BigInteger.valueOf(100_000_000L);
	private final Node node;
	private final TransactionReference classpathOfManifest;
	private final StorageReference manifest;
	private final StorageReference gasStation;
	private final StorageReference versions;
	private final StorageReference validators;
	private final StorageReference initialValidators;
	private final StorageReference accountsLedger;
	private final StorageReference gamete;
	private final String toString;

	private final static Logger LOGGER = Logger.getLogger(ManifestHelperImpl.class.getName());

	/**
	 * Creates an object that helps with the access to the manifest of a node.
	 * 
	 * @param node the node whose manifest is considered
	 * @throws InterruptedException if the current thread is interrupted while performing the operation
	 * @throws TimeoutException if the operation does not complete within the expected time window
	 * @throws TransactionRejectedException if some transaction gets rejected
	 * @throws TransactionException if some transaction fails
	 * @throws CodeExecutionException if some transaction throws an exception
	 * @throws UninitializedNodeException if the node is not initialized yet
	 * @throws UnexpectedCodeException if the Takamaka code installed in the node is not as expected
	 * @throws ClosedNodeException if the node is already closed
	 * @throws MisbehavingNodeException if the node is misbehaving
	 */
	public ManifestHelperImpl(Node node) throws TimeoutException, InterruptedException, TransactionRejectedException, TransactionException, CodeExecutionException, UninitializedNodeException, UnexpectedCodeException, ClosedNodeException, MisbehavingNodeException {
		this.node = node;
		this.manifest = node.getManifest();

		try {
			this.classpathOfManifest = node.getClassTag(manifest).getJar();
		}
		catch (UnknownReferenceException e) {
			throw new MisbehavingNodeException("The manifest is set but it cannot be found in store", e);
		}

		this.validators = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_VALIDATORS, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_VALIDATORS))
				.asReturnedReference(MethodSignatures.GET_VALIDATORS, UnexpectedValueException::new);
		this.initialValidators = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_INITIAL_VALIDATORS, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_INITIAL_VALIDATORS))
				.asReturnedReference(MethodSignatures.GET_INITIAL_VALIDATORS, UnexpectedValueException::new);
		this.gasStation = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_GAS_STATION, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_GAS_STATION))
				.asReturnedReference(MethodSignatures.GET_GAS_STATION, UnexpectedValueException::new);
		this.versions = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_VERSIONS, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_VERSIONS))
				.asReturnedReference(MethodSignatures.GET_VERSIONS, UnexpectedValueException::new);
		this.accountsLedger = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_ACCOUNTS_LEDGER, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_ACCOUNTS_LEDGER))
				.asReturnedReference(MethodSignatures.GET_ACCOUNTS_LEDGER, UnexpectedValueException::new);
		this.gamete = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_GAMETE, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_GAMETE))
				.asReturnedReference(MethodSignatures.GET_GAMETE, UnexpectedValueException::new);
		this.toString = asString();
	}

	@Override
	public StorageReference getAccountsLedger() {
		return accountsLedger;
	}

	@Override
	public StorageReference getInitialValidators() {
		return initialValidators;
	}

	@Override
	public StorageReference getValidators() {
		return validators;
	}

	@Override
	public StorageReference getManifest() {
		return manifest;
	}

	@Override
	public StorageReference getVersions() {
		return versions;
	}

	@Override
	public StorageReference getGamete() {
		return gamete;
	}

	@Override
	public StorageReference getGasStation() {
		return gasStation;
	}

	@Override
	public String getChainId() throws ClosedNodeException, TimeoutException, InterruptedException {
		// this cannot be precomputed as, for instance, the manifest, since it might change
		return node.getConfig().getChainId();
	}

	@Override
	public String toString() {
		return toString;
	}

	private String asString() throws TransactionRejectedException, TransactionException, CodeExecutionException, TimeoutException, InterruptedException, UnexpectedCodeException, ClosedNodeException {
		var builder = new StringBuilder();

		builder.append("|-- takamaka code: ").append(classpathOfManifest).append("\n");
		builder.append("`-- manifest: ").append(manifest).append("\n");

		String genesisTime = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(gamete, _100_000, classpathOfManifest, MethodSignatures.GET_GENESIS_TIME, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_GENESIS_TIME))
				.asReturnedString(MethodSignatures.GET_GENESIS_TIME, UnexpectedValueException::new);
		builder.append("   |-- genesis time: ").append(genesisTime).append("\n");

		builder.append("   |-- chain id: ").append(getChainId()).append("\n");

		int maxDependencies = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_MAX_DEPENDENCIES, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_MAX_DEPENDENCIES))
				.asReturnedInt(MethodSignatures.GET_MAX_DEPENDENCIES, UnexpectedValueException::new);

		builder.append("   |-- max dependencies: ").append(maxDependencies).append("\n");

		long maxCumulativeSizeOfDependencies = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_MAX_CUMULATIVE_SIZE_OF_DEPENDENCIES, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_MAX_CUMULATIVE_SIZE_OF_DEPENDENCIES))
				.asReturnedLong(MethodSignatures.GET_MAX_CUMULATIVE_SIZE_OF_DEPENDENCIES, UnexpectedValueException::new);

		builder.append("   |-- max cumulative size of dependencies: ").append(maxCumulativeSizeOfDependencies).append("\n");

		long maxRequestSize = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_MAX_REQUEST_SIZE, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_MAX_REQUEST_SIZE))
				.asReturnedLong(MethodSignatures.GET_MAX_REQUEST_SIZE, UnexpectedValueException::new);

		builder.append("   |-- max request size: ").append(maxRequestSize).append("\n");

		boolean allowsUnsignedFaucet = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.ALLOWS_UNSIGNED_FAUCET, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.ALLOWS_UNSIGNED_FAUCET))
				.asReturnedBoolean(MethodSignatures.ALLOWS_UNSIGNED_FAUCET, UnexpectedValueException::new);

		builder.append("   |-- allows unsigned faucet: ").append(allowsUnsignedFaucet).append("\n");

		boolean skipsVerification = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.SKIPS_VERIFICATION, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.SKIPS_VERIFICATION))
				.asReturnedBoolean(MethodSignatures.SKIPS_VERIFICATION, UnexpectedValueException::new);

		builder.append("   |-- skips verification: ").append(skipsVerification).append("\n");

		String signature = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_SIGNATURE, manifest))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_SIGNATURE))
				.asReturnedString(MethodSignatures.GET_SIGNATURE, UnexpectedValueException::new);

		builder.append("   |-- signature: ").append(signature).append("\n");

		builder.append("   |-- gamete: ").append(gamete).append("\n");

		BigInteger balanceOfGamete = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.BALANCE, gamete))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.BALANCE))
				.asReturnedBigInteger(MethodSignatures.BALANCE, UnexpectedValueException::new);

		builder.append("   |  |-- balance: ").append(balanceOfGamete).append("\n");

		BigInteger maxFaucet = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_MAX_FAUCET, gamete))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_MAX_FAUCET))
				.asReturnedBigInteger(MethodSignatures.GET_MAX_FAUCET, UnexpectedValueException::new);

		builder.append("   |  `-- max faucet: ").append(maxFaucet).append("\n");

		builder.append("   |-- gas station: ").append(gasStation).append("\n");

		BigInteger initialGasPrice = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_INITIAL_GAS_PRICE, gasStation))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_INITIAL_GAS_PRICE))
				.asReturnedBigInteger(MethodSignatures.GET_INITIAL_GAS_PRICE, UnexpectedValueException::new);

		builder.append("   |  |-- initial gas price: ").append(initialGasPrice).append("\n");

		BigInteger gasPrice = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_GAS_PRICE, gasStation))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_GAS_PRICE))
				.asReturnedBigInteger(MethodSignatures.GET_GAS_PRICE, UnexpectedValueException::new);

		builder.append("   |  |-- gas price: ").append(gasPrice).append("\n");

		BigInteger maxGasPerTransaction = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_MAX_GAS_PER_TRANSACTION, gasStation))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_MAX_GAS_PER_TRANSACTION))
				.asReturnedBigInteger(MethodSignatures.GET_MAX_GAS_PER_TRANSACTION, UnexpectedValueException::new);

		builder.append("   |  |-- max gas per transaction: ").append(maxGasPerTransaction).append("\n");

		boolean ignoresGasPrice = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.IGNORES_GAS_PRICE, gasStation))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.IGNORES_GAS_PRICE))
				.asReturnedBoolean(MethodSignatures.IGNORES_GAS_PRICE, UnexpectedValueException::new);

		builder.append("   |  |-- ignores gas price: ").append(ignoresGasPrice).append("\n");

		BigInteger targetGasAtReward = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_TARGET_GAS_AT_REWARD, gasStation))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_TARGET_GAS_AT_REWARD))
				.asReturnedBigInteger(MethodSignatures.GET_TARGET_GAS_AT_REWARD, UnexpectedValueException::new);

		builder.append("   |  |-- target gas at reward: ").append(targetGasAtReward).append("\n");

		long oblivion = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_OBLIVION, gasStation))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_OBLIVION))
				.asReturnedLong(MethodSignatures.GET_OBLIVION, UnexpectedValueException::new);

		builder.append(String.format("   |  `-- oblivion: %d (ie. %.2f%%)\n", oblivion, 100.0 * oblivion / 1_000_000));

		builder.append("   |-- validators: ").append(validators).append("\n");

		StorageReference shares;
		{
			var method = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_VIEW, "getShares", StorageTypes.STORAGE_MAP_VIEW);
			shares = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, method, validators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(method))
					.asReturnedReference(method, UnexpectedValueException::new);
		}

		int numOfValidators = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_MAP_VIEW_SIZE, shares))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_MAP_VIEW_SIZE))
				.asReturnedInt(MethodSignatures.STORAGE_MAP_VIEW_SIZE, UnexpectedValueException::new);

		StorageReference offers;
		{
			var method = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY, "getOffers", StorageTypes.STORAGE_SET_VIEW);
			offers = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, method, validators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(method))
					.asReturnedReference(method, UnexpectedValueException::new);
		}

		int numOfOffers = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_SET_VIEW_SIZE, offers))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_SET_VIEW_SIZE))
				.asReturnedInt(MethodSignatures.STORAGE_SET_VIEW_SIZE, UnexpectedValueException::new);

		int buyerSurcharge;

		try {
			buyerSurcharge = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.TENDERMINT_VALIDATORS_GET_BUYER_SURCHARGE, validators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.TENDERMINT_VALIDATORS_GET_BUYER_SURCHARGE))
					.asReturnedInt(MethodSignatures.TENDERMINT_VALIDATORS_GET_BUYER_SURCHARGE, UnexpectedValueException::new);

			builder.append(String.format("   |  |-- surcharge for buying validation power: %d (ie. %.6f%%)\n", buyerSurcharge, buyerSurcharge / 1_000_000.0));

			int slashingForMisbehaving = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall(manifest, _100_000, classpathOfManifest, MethodSignatures.TENDERMINT_VALIDATORS_GET_SLASHING_FOR_MISBEHAVING, validators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.TENDERMINT_VALIDATORS_GET_SLASHING_FOR_MISBEHAVING))
					.asReturnedInt(MethodSignatures.TENDERMINT_VALIDATORS_GET_SLASHING_FOR_MISBEHAVING, UnexpectedValueException::new);

			builder.append(String.format("   |  |-- slashing for misbehaving validators: %d (ie. %.6f%%)\n", slashingForMisbehaving, slashingForMisbehaving / 1_000_000.0));

			int slashingForNotBehaving = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.TENDERMINT_VALIDATORS_GET_SLASHING_FOR_NOT_BEHAVING, validators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.TENDERMINT_VALIDATORS_GET_SLASHING_FOR_NOT_BEHAVING))
					.asReturnedInt(MethodSignatures.TENDERMINT_VALIDATORS_GET_SLASHING_FOR_NOT_BEHAVING, UnexpectedValueException::new);

			builder.append(String.format("   |  |-- slashing for not behaving validators: %d (ie. %.6f%%)\n", slashingForNotBehaving, slashingForNotBehaving / 1_000_000.0));

			int percentStaked = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.TENDERMINT_VALIDATORS_GET_PERCENT_STAKED, validators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.TENDERMINT_VALIDATORS_GET_PERCENT_STAKED))
					.asReturnedInt(MethodSignatures.TENDERMINT_VALIDATORS_GET_PERCENT_STAKED, UnexpectedValueException::new);

			builder.append(String.format("   |  |-- percent of validators' reward that gets staked: %d (ie. %.6f%%)\n", percentStaked, percentStaked / 1_000_000.0));
		}
		catch (TransactionException e) {
			// this occurs if the node has no such fields, which is well possible: Mokamint or disk nodes do not have them in their validators object
			LOGGER.info("could not find buyerSyrcharge, slashingForMisbehaving, slashingForNotBehaving and percentStaked in the validators object");
			buyerSurcharge = 0;
		}

		builder.append("   |  |-- number of validators: ").append(numOfValidators).append("\n");

		var validatorsArray = new StorageReference[numOfValidators];
		for (int num = 0; num < numOfValidators; num++)
			validatorsArray[num] = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_MAP_VIEW_SELECT, shares, StorageValues.intOf(num)))
			.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_MAP_VIEW_SELECT))
			.asReturnedReference(MethodSignatures.STORAGE_SET_VIEW_SELECT, UnexpectedValueException::new);

		Map<StorageReference, SortedSet<StorageReference>> offersPerValidator = new HashMap<>();
		NonVoidMethodSignature getSeller = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_OFFER, "getSeller", StorageTypes.PAYABLE_CONTRACT);
		for (int num = 0; num < numOfOffers; num++) {
			var offer = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_SET_VIEW_SELECT, offers, StorageValues.intOf(num)))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_SET_VIEW_SELECT))
					.asReturnedReference(MethodSignatures.STORAGE_SET_VIEW_SELECT, UnexpectedValueException::new);
			var seller = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, getSeller, offer))
					.orElseThrow(() -> new UnexpectedVoidMethodException(getSeller))
					.asReturnedReference(getSeller, UnexpectedValueException::new);

			// the set of offers might contain expired offers since it gets updated lazily
			boolean isOngoing;
			{
				NonVoidMethodSignature method = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_OFFER, "isOngoing", StorageTypes.BOOLEAN);
				isOngoing = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall(manifest, _100_000, classpathOfManifest, method, offer))
						.orElseThrow(() -> new UnexpectedVoidMethodException(method))
						.asReturnedBoolean(method, UnexpectedValueException::new);
			}

			if (isOngoing)
				offersPerValidator.computeIfAbsent(seller, _seller -> new TreeSet<>()).add(offer);
		}

		for (int num = 0; num < numOfValidators; num++) {
			StorageReference validator = validatorsArray[num];

			builder.append("   |  |-- validator #").append(num).append(": ").append(validator).append("\n");

			String id = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.ID, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.ID))
					.asReturnedString(MethodSignatures.ID, UnexpectedValueException::new);

			builder.append("   |  |  |-- id: ").append(id).append("\n");

			BigInteger balanceOfValidator = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.BALANCE, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.BALANCE))
					.asReturnedBigInteger(MethodSignatures.BALANCE, UnexpectedValueException::new);

			builder.append("   |  |  |-- balance: ").append(balanceOfValidator).append("\n");

			BigInteger stakedForValidator = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_STAKE, validators, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_STAKE))
					.asReturnedBigInteger(MethodSignatures.GET_STAKE, UnexpectedValueException::new);

			builder.append("   |  |  |-- staked: ").append(stakedForValidator).append("\n");

			BigInteger power = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_MAP_VIEW_GET, shares, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_MAP_VIEW_GET))
					.asReturnedBigInteger(MethodSignatures.STORAGE_MAP_VIEW_GET, UnexpectedValueException::new);

			SortedSet<StorageReference> saleOffers = offersPerValidator.get(validator);
			if (saleOffers == null)
				builder.append("   |  |  `-- power: ").append(power).append("\n");
			else {
				builder.append("   |  |  |-- power: ").append(power).append("\n");
				int counter = 0, last = saleOffers.size() - 1;
				for (StorageReference offer: saleOffers) {
					boolean isLast = counter == last;

					if (isLast)
						builder.append("   |  |  `-- sale offer #" + counter + ": ").append(offer).append("\n");
					else
						builder.append("   |  |  |-- sale offer #" + counter + ": ").append(offer).append("\n");

					BigInteger powerOnSale;
					{
						NonVoidMethodSignature method = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_OFFER, "getSharesOnSale", StorageTypes.BIG_INTEGER);
						powerOnSale = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
								(manifest, _100_000, classpathOfManifest, method, offer))
								.orElseThrow(() -> new UnexpectedVoidMethodException(method))
								.asReturnedBigInteger(method, UnexpectedValueException::new);
					}

					BigInteger cost;
					{
						NonVoidMethodSignature getCost = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_OFFER, "getCost", StorageTypes.BIG_INTEGER);
						cost = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
								(manifest, _100_000, classpathOfManifest, getCost, offer))
								.orElseThrow(() -> new UnexpectedVoidMethodException(getCost))
								.asReturnedBigInteger(getCost, UnexpectedValueException::new);
					}

					BigInteger costWithSurchage = cost.multiply(BigInteger.valueOf(buyerSurcharge + 100_000_000)).divide(_100_000_000);

					Date expiration;
					{
						var getExpiration = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_OFFER, "getExpiration", StorageTypes.LONG);
						expiration = new Date(node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall(manifest, _100_000, classpathOfManifest, getExpiration, offer))
								.orElseThrow(() -> new UnexpectedVoidMethodException(getExpiration))
								.asReturnedLong(getExpiration, UnexpectedValueException::new));
					}

					StorageValue buyer;

					{
						var getBuyer = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_OFFER, "getBuyer", StorageTypes.PAYABLE_CONTRACT);
						buyer = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall(manifest, _100_000, classpathOfManifest, getBuyer, offer))
							.orElseThrow(() -> new UnexpectedVoidMethodException(getBuyer));
					}

					if (isLast) {
						builder.append("   |  |     |-- power on sale: ").append(powerOnSale).append("\n");
						if (buyer instanceof StorageReference) // it might be a NullValue instead
							builder.append("   |  |     ├─ reserved buyer: ").append(buyer).append("\n");
						builder.append("   |  |     |-- cost: ").append(cost).append("\n");
						builder.append("   |  |     |-- cost with surcharge: ").append(costWithSurchage).append("\n");
						builder.append("   |  |     `-- expiration: ").append(expiration).append("\n");
					}
					else {
						builder.append("   |  |  |  |-- power on sale: ").append(powerOnSale).append("\n");
						if (buyer instanceof StorageReference)
							builder.append("   |  |  |  |-- reserved buyer: ").append(buyer).append("\n");
						builder.append("   |  |  |  |-- cost: ").append(cost).append("\n");
						builder.append("   |  |  |  |-- cost with surcharge: ").append(costWithSurchage).append("\n");
						builder.append("   |  |  |  `-- expiration: ").append(expiration).append("\n");
					}

					counter++;
				}
			}
		}

		BigInteger initialSupply = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_INITIAL_SUPPLY, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_INITIAL_SUPPLY))
				.asReturnedBigInteger(MethodSignatures.GET_INITIAL_SUPPLY, UnexpectedValueException::new);

		builder.append("   |  |-- initial supply: ").append(initialSupply).append("\n");

		BigInteger currentSupply = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_CURRENT_SUPPLY, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_CURRENT_SUPPLY))
				.asReturnedBigInteger(MethodSignatures.GET_CURRENT_SUPPLY, UnexpectedValueException::new);

		builder.append("   |  |-- current supply: ").append(currentSupply).append("\n");

		BigInteger finalSupply = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_FINAL_SUPPLY, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_FINAL_SUPPLY))
				.asReturnedBigInteger(MethodSignatures.GET_FINAL_SUPPLY, UnexpectedValueException::new);

		builder.append("   |  |-- final supply: ").append(finalSupply).append("\n");

		BigInteger heightAtFinalSupply = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_HEIGHT_AT_FINAL_SUPPLY, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_HEIGHT_AT_FINAL_SUPPLY))
				.asReturnedBigInteger(MethodSignatures.GET_HEIGHT_AT_FINAL_SUPPLY, UnexpectedValueException::new);

		builder.append("   |  |-- height at final supply: ").append(heightAtFinalSupply).append("\n");

		BigInteger height = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_HEIGHT, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_HEIGHT))
				.asReturnedBigInteger(MethodSignatures.GET_HEIGHT, UnexpectedValueException::new);

		builder.append("   |  |-- height: ").append(height).append("\n");

		BigInteger numberOfTransactions = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_NUMBER_OF_TRANSACTIONS, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_NUMBER_OF_TRANSACTIONS))
				.asReturnedBigInteger(MethodSignatures.GET_NUMBER_OF_TRANSACTIONS, UnexpectedValueException::new);

		builder.append("   |  |-- number of transactions: ").append(numberOfTransactions).append("\n");

		BigInteger ticketForNewPoll = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_TICKET_FOR_NEW_POLL, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_TICKET_FOR_NEW_POLL))
				.asReturnedBigInteger(MethodSignatures.GET_TICKET_FOR_NEW_POLL, UnexpectedValueException::new);

		builder.append("   |  |-- ticket for new poll: ").append(ticketForNewPoll).append("\n");

		StorageReference polls = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_POLLS, validators))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_POLLS))
				.asReturnedReference(MethodSignatures.GET_POLLS, UnexpectedValueException::new);

		int numOfPolls = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_SET_VIEW_SIZE, polls))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_SET_VIEW_SIZE))
				.asReturnedInt(MethodSignatures.STORAGE_SET_VIEW_SIZE, UnexpectedValueException::new);

		if (numOfPolls == 0)
			builder.append("   |  `-- number of polls: ").append(numOfPolls).append("\n");
		else
			builder.append("   |  |-- number of polls: ").append(numOfPolls).append("\n");

		for (int num = 0; num < numOfPolls; num++) {
			var poll = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_SET_VIEW_SELECT, polls, StorageValues.intOf(num)))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_SET_VIEW_SELECT))
					.asReturnedReference(MethodSignatures.STORAGE_SET_VIEW_SELECT, UnexpectedValueException::new);

			boolean isLast = num == numOfPolls - 1;

			if (isLast)
				builder.append("   |  `-- poll #").append(num).append(": ").append(poll).append("\n");
			else
				builder.append("   |  |-- poll #").append(num).append(": ").append(poll).append("\n");

			String description;
			{
				var method = MethodSignatures.ofNonVoid(StorageTypes.POLL, "getDescription", StorageTypes.STRING);
				description = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
						(manifest, _100_000, classpathOfManifest, method, poll))
						.orElseThrow(() -> new UnexpectedVoidMethodException(method))
						.asReturnedString(method, UnexpectedValueException::new);
			}

			if (isLast)
				builder.append("   |     `-- description: ").append(description).append("\n");
			else
				builder.append("   |  |  `-- description: ").append(description).append("\n");
		}

		builder.append("   |-- initial validators: ").append(initialValidators).append("\n");

		{
			var method = MethodSignatures.ofNonVoid(StorageTypes.SHARED_ENTITY_VIEW, "getShares", StorageTypes.STORAGE_MAP_VIEW);
			shares = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, method, initialValidators))
					.orElseThrow(() -> new UnexpectedVoidMethodException(method))
					.asReturnedReference(method, UnexpectedValueException::new);
		}

		int numOfInitialValidators = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_MAP_VIEW_SIZE, shares))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_MAP_VIEW_SIZE))
				.asReturnedInt(MethodSignatures.STORAGE_MAP_VIEW_SIZE, UnexpectedValueException::new);

		if (numOfInitialValidators == 0)
			builder.append("   |  `-- number of initial validators: 0\n");
		else
			builder.append("   |  |-- number of initial validators: ").append(numOfInitialValidators).append("\n");

		for (int num = 0; num < numOfInitialValidators; num++) {
			var validator = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_MAP_VIEW_SELECT, shares, StorageValues.intOf(num)))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_MAP_VIEW_SELECT))
					.asReturnedReference(MethodSignatures.STORAGE_MAP_VIEW_SELECT, UnexpectedValueException::new);

			boolean isLast = num == numOfInitialValidators - 1;

			if (isLast)
				builder.append("   |  `-- initial validator #").append(num).append(": ").append(validator).append("\n");
			else
				builder.append("   |  |-- initial validator #").append(num).append(": ").append(validator).append("\n");

			String id = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.ID, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.ID))
					.asReturnedString(MethodSignatures.ID, UnexpectedValueException::new);

			if (isLast)
				builder.append("   |     |-- id: ").append(id).append("\n");
			else
				builder.append("   |  |  |-- id: ").append(id).append("\n");

			BigInteger balanceOfValidator = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.BALANCE, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.BALANCE))
					.asReturnedBigInteger(MethodSignatures.BALANCE, UnexpectedValueException::new);

			if (isLast)
				builder.append("   |     |-- balance: ").append(balanceOfValidator).append("\n");
			else
				builder.append("   |  |  |-- balance: ").append(balanceOfValidator).append("\n");

			BigInteger power = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
					(manifest, _100_000, classpathOfManifest, MethodSignatures.STORAGE_MAP_VIEW_GET, shares, validator))
					.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.STORAGE_MAP_VIEW_GET))
					.asReturnedBigInteger(MethodSignatures.STORAGE_MAP_VIEW_GET, UnexpectedValueException::new);

			if (isLast)
				builder.append("   |     `-- power: ").append(power).append("\n");
			else
				builder.append("   |  |  `-- power: ").append(power).append("\n");
		}

		builder.append("   |-- accountsLedger: ").append(accountsLedger).append("\n");

		builder.append("   `-- versions: ").append(versions).append("\n");

		long verificationVersion = node.runInstanceMethodCallTransaction(TransactionRequests.instanceViewMethodCall
				(manifest, _100_000, classpathOfManifest, MethodSignatures.GET_VERIFICATION_VERSION, versions))
				.orElseThrow(() -> new UnexpectedVoidMethodException(MethodSignatures.GET_VERIFICATION_VERSION))
				.asReturnedLong(MethodSignatures.GET_VERIFICATION_VERSION, UnexpectedValueException::new);

		builder.append("      `-- verificationVersion: ").append(verificationVersion);

		return builder.toString();
	}
}