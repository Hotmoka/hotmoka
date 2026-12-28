/*
Copyright 2024 Fausto Spoto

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

package io.hotmoka.node.local.internal;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.hotmoka.crypto.api.Hasher;
import io.hotmoka.node.FieldSignatures;
import io.hotmoka.node.TransactionReferences;
import io.hotmoka.node.Transactions;
import io.hotmoka.node.api.TransactionRejectedException;
import io.hotmoka.node.api.UnknownReferenceException;
import io.hotmoka.node.api.nodes.ConsensusConfig;
import io.hotmoka.node.api.requests.InitializationTransactionRequest;
import io.hotmoka.node.api.requests.JarStoreInitialTransactionRequest;
import io.hotmoka.node.api.requests.NonInitialTransactionRequest;
import io.hotmoka.node.api.requests.SystemTransactionRequest;
import io.hotmoka.node.api.requests.TransactionRequest;
import io.hotmoka.node.api.responses.FailedTransactionResponse;
import io.hotmoka.node.api.responses.GameteCreationTransactionResponse;
import io.hotmoka.node.api.responses.InitializationTransactionResponse;
import io.hotmoka.node.api.responses.JarStoreInitialTransactionResponse;
import io.hotmoka.node.api.responses.NonInitialTransactionResponse;
import io.hotmoka.node.api.responses.TransactionResponse;
import io.hotmoka.node.api.responses.TransactionResponseWithEvents;
import io.hotmoka.node.api.responses.TransactionResponseWithUpdates;
import io.hotmoka.node.api.transactions.Transaction;
import io.hotmoka.node.api.transactions.TransactionReference;
import io.hotmoka.node.api.updates.Update;
import io.hotmoka.node.api.values.StorageReference;
import io.hotmoka.node.local.LocalNodeException;
import io.hotmoka.node.local.api.FieldNotFoundException;
import io.hotmoka.node.local.api.LocalNodeConfig;
import io.hotmoka.node.local.api.StoreCache;
import io.hotmoka.node.local.api.StoreTransformation;
import io.hotmoka.node.local.internal.builders.ExecutionEnvironment;
import io.hotmoka.verification.api.TakamakaClassLoader;

/**
 * Partial implementation of a store transformation. This is not thread-safe hence it must
 * be used by a thread at a time or shared under synchronization.
 * 
 * @param <N> the type of the node whose store performs this transformation
 * @param <C> the type of the configuration of the node whose store performs this transformation
 * @param <S> the type of the store that performs this transformation
 * @param <T> the type of this store transformation
 */
public abstract class AbstractStoreTransformationImpl<N extends AbstractLocalNodeImpl<N,C,S,T>, C extends LocalNodeConfig<C,?>, S extends AbstractStoreImpl<N,C,S,T>, T extends AbstractStoreTransformationImpl<N,C,S,T>> extends ExecutionEnvironment implements StoreTransformation<S, T> {
	private final static Logger LOGGER = Logger.getLogger(AbstractStoreTransformationImpl.class.getName());

	/**
	 * The store from which the transformation started.
	 */
	private final S store;

	/**
	 * The transactions added during this transformation. We use a linked hash map so that
	 * they are kept and iterated in order of addition, which guarantees determinism.
	 */
	private final LinkedHashMap<TransactionReference, Transaction> deltaTransactions = new LinkedHashMap<>();

	/**
	 * The references of the transactions delivered during this transformation. Normally, this set
	 * coincides with the set of keys of {@link #deltaTransactions}, but when transactions get reverified
	 * and replaced, in which case they are part of {@link #deltaTransactions} (since they must be applied
	 * to the final store of this transaction) but they are not considered as delivered during this transformation.
	 */
	private final Set<TransactionReference> deliveredTransactions = new HashSet<>();

	/**
	 * The histories of the objects created during this transformation.
	 */
	private final Map<StorageReference, TransactionReference[]> deltaHistories = new HashMap<>();

	/**
	 * The storage reference of the manifest added during this transformation, if any.
	 */
	private volatile StorageReference deltaManifest;

	/**
	 * The reference to the transaction that installed the jar of the class of the manifest, if any.
	 */
	private volatile TransactionReference deltaTakamakaCode;

	/**
	 * The cache used during this transformation.
	 */
	private volatile StoreCache cache;

	/**
	 * The gas consumed for CPU execution, RAM or storage in this transformation.
	 */
	private volatile BigInteger gasConsumed;

	/**
	 * The reward to send to the miners, accumulated during this transformation.
	 */
	private volatile BigInteger reward;

	/**
	 * The current time to use for the execution of transactions delivered into this transformation.
	 */
	private final long now;

	/**
	 * Enough gas for a simple method such as the coinbase transactions.
	 */
	protected final static BigInteger _500_000 = BigInteger.valueOf(500_000L);

	/**
	 * Creates a transformation whose transactions that starts from the given store.
	 * 
	 * @param store the initial store of the transformation
	 * @param consensus the consensus to use for the execution of transactions in the transformation
	 * @param now the current time to use for the execution of the transactions delivered into the transformation
	 */
	protected AbstractStoreTransformationImpl(S store, ConsensusConfig<?,?> consensus, long now) {
		this.store = store;
		this.now = now;
		this.cache = store.getCache().setConfig(consensus);
		this.gasConsumed = BigInteger.ZERO;
		this.reward = BigInteger.ZERO;
	}

	@Override
	public final S getInitialStore() {
		return store;
	}

	@Override
	public final TransactionResponse deliverTransaction(TransactionRequest<?> request) throws TransactionRejectedException, InterruptedException {
		var reference = TransactionReferences.of(getHasher().hash(request));
		String referenceAsString = reference.toString();

		LOGGER.info(referenceAsString + ": delivering start");

		var responseCreation = responseBuilderFor(reference, request).getResponseCreation();
		TransactionResponse response = responseCreation.getResponse();
		push(reference, request, response);
		responseCreation.replaceReverifiedResponses();
		takeNoteForNextReward(request, response);
		updateCaches(request, response, responseCreation.getClassLoader());

		LOGGER.info(referenceAsString + ": delivering success");

		return response;
	}

	@Override
	public final int deliveredCount() {
		// we do not consider the replaced transactions
		return deliveredTransactions.size();
	}

	@Override
	public final TransactionRequest<?> getRequest(TransactionReference reference) throws UnknownReferenceException {
		// first we check in the delta, then in the initial store
		var transaction = deltaTransactions.get(reference);
		return transaction != null ? transaction.getRequest() : store.getRequest(reference);
	}

	@Override
	public final TransactionResponse getResponse(TransactionReference reference) throws UnknownReferenceException {
		// first we check in the delta, then in the initial store
		var transaction = deltaTransactions.get(reference);
		return transaction != null ? transaction.getResponse() : store.getResponse(reference);
	}

	@Override
	public final Stream<TransactionReference> getHistory(StorageReference object) throws UnknownReferenceException {
		// first we check in the delta, then in the initial store
		var history = deltaHistories.get(object);
		return history != null ? Stream.of(history) : store.getHistory(object);
	}

	@Override
	public final Optional<StorageReference> getManifest() {
		// first we check in the delta, then in the initial store
		StorageReference manifest = deltaManifest;
		return manifest != null ? Optional.of(manifest) : store.getManifest();
	}

	@Override
	public final Optional<TransactionReference> getTakamakaCode() {
		// first we check in the delta, then in the initial store
		TransactionReference takamakaCode = deltaTakamakaCode;
		return takamakaCode != null ? Optional.of(takamakaCode) : store.getTakamakaCode();
	}

	@Override
	public final long getNow() {
		return now;
	}

	@Override
	public final void forEachDeliveredTransaction(BiConsumer<TransactionReference, Transaction> action) {
		deltaTransactions.entrySet().stream()
			// we do not consider the replaced transactions
			.filter(entry -> deliveredTransactions.contains(entry.getKey()))
			.forEachOrdered(entry -> action.accept(entry.getKey(), entry.getValue()));
	}

	@Override
	protected final <X> Future<X> submit(Callable<X> task) {
		return store.getNode().getExecutors().submit(task);
	}

	@Override
	protected StoreCache getCache() {
		return cache;
	}

	/**
	 * Yields the transactions added during this transformation. They are kept in order of addition.
	 * 
	 * @return the requests
	 */
	protected final LinkedHashMap<TransactionReference, Transaction> getDeltaTransactions() {
		return deltaTransactions;
	}

	/**
	 * Yields the histories of the objects created during this transformation.
	 * 
	 * @return the histories
	 */
	protected final Map<StorageReference, TransactionReference[]> getDeltaHistories() {
		return deltaHistories;
	}

	/**
	 * Yields the storage reference of the manifest added during this transformation, if any.
	 * 
	 * @return the storage reference of the manifest added during this transformation, if any
	 */
	protected final Optional<StorageReference> getDeltaManifest() {
		return Optional.ofNullable(deltaManifest);
	}

	/**
	 * Yields the reference to the transaction that installed the class of the manifest, if any.
	 * 
	 * @return the reference to the transaction that installed the class of the manifest, if any
	 */
	protected final Optional<TransactionReference> getDeltaTakamakaCode() {
		return Optional.ofNullable(deltaTakamakaCode);
	}

	@Override
	protected final Hasher<TransactionRequest<?>> getHasher() {
		return store.getHasher();
	}

	/**
	 * Yields the reward to send to the miners, accumulated during this transformation.
	 * 
	 * @return the reward
	 */
	protected final BigInteger getReward() {
		return reward;
	}

	/**
	 * Yields the gas consumed for CPU execution, RAM or storage in this transformation.
	 * 
	 * @return the gas consumed
	 */
	protected final BigInteger getGasConsumed() {
		return gasConsumed;
	}

	/**
	 * Updates the caches, if needed, after the addition of the given response into store.
	 * 
	 * @param request the request of the transaction added to the store
	 * @param response the response added to the store
	 * @param classLoader the class loader of the transaction that computed {@code response}
	 * @throws InterruptedException if the current thread is interrupted before completing the operation
	 */
	protected void updateCaches(TransactionRequest<?> request, TransactionResponse response, TakamakaClassLoader classLoader) throws InterruptedException {
		if (manifestMightHaveChanged(response)) {
			StorageReference manifest = getManifest().orElseThrow(() -> new LocalNodeException("The manifest has just been set, so it should have been found"));
			cache = cache.setValidators(extractValidators(manifest));
			LOGGER.info("the validators cache has been updated since it might have changed");
			cache = cache.setGasStation(extractGasStation(manifest));
			LOGGER.info("the gas station cache has been updated since it might have changed");
			cache = cache.setVersions(extractVersions(manifest));
			LOGGER.info("the versions manager cache has been updated since it might have changed");
			cache = cache.invalidateClassLoaders();
			LOGGER.info("the class loaders cache has been reset");
		}

		if (jarForTakamakaCodeMightHaveBeenReplaced(request)) {
			cache = cache.invalidateClassLoaders();
			LOGGER.info("the class loaders cache has been reset");
		}

		if (consensusParametersMightHaveChanged(response, classLoader)) {
			StorageReference manifest = getManifest().orElseThrow(() -> new LocalNodeException("Some consensus parameter just changed, hence the manifest should be set"));
			long versionBefore = cache.getConfig().getVerificationVersion();
			cache = cache.setConfig(extractConsensus(manifest)).invalidateClassLoaders();
			long versionAfter = cache.getConfig().getVerificationVersion();
			LOGGER.info("the consensus parameters cache has been updated since it might have changed");

			if (versionBefore != versionAfter)
				LOGGER.info("the version of the verification module has changed from " + versionBefore + " to " + versionAfter);
		}

		if (gasPriceMightHaveChanged(response, classLoader)) {
			StorageReference manifest = getManifest().orElseThrow(() -> new LocalNodeException("The gas price just changed, hence the manifest should be set"));
			BigInteger newGasPrice = extractGasPrice(manifest);
			cache = cache.setGasPrice(newGasPrice);
			LOGGER.info("the gas cache has been updated since it might have changed: the new gas price is " + newGasPrice);
		}
	}

	/**
	 * Writes in this transformation the given response for the given transaction reference, that already exists in store.
	 * 
	 * @param reference the reference of the transaction
	 * @param request the request of the transaction
	 * @param response the response of the transaction
	 * @throws UnknownReferenceException if {@code reference} is unknown
	 */
	protected final void replaceResponse(TransactionReference reference, TransactionRequest<?> request, TransactionResponse response) throws UnknownReferenceException {
		deltaTransactions.put(reference, Transactions.of(request, response));
	}

	/**
	 * Yields the creator of the given event.
	 * 
	 * @param event the reference to the event; this is assumed to actually refer an event
	 * @return the creator of {@code event}
	 */
	protected final StorageReference getCreatorOfEvent(StorageReference event) {
		try {
			return getReferenceField(event, FieldSignatures.EVENT_CREATOR_FIELD);
		}
		catch (UnknownReferenceException | FieldNotFoundException e) {
			// since reference is assumed to refer to an event in store, it must exist and have a creator or otherwise the store is corrupted
			throw new LocalNodeException(e);
		}
	}

	/**
	 * Computes how many coins have been minted during the last reward:
	 * it is the price of the gas distributed minus the same price without inflation.
	 * 
	 * @param manifest the manifest of the node
	 * @param validators the validators object of the node
	 * @return the number of minted coins
	 * @throws InterruptedException if the current thread is interrupted during the operation
	 */
	protected final BigInteger getCoinsMinted(StorageReference manifest, StorageReference validators) throws InterruptedException {
		var config = cache.getConfig();
		BigInteger height = extractHeight(manifest, validators);
		BigInteger finalSupply = config.getFinalSupply();
		BigInteger heightAtFinalSupply = config.getHeightAtFinalSupply();

		// in order to compute how much must be minted at this reward, we use the following formula, which models a parabolic curve:
		// 1) passing at (heightAtFinalHeight,0)
		// 2) passing at (0,first mint)
		// 3) whose derivative is zero at (heightAtFinalHeight,0)
		// 4) whose integral from 0 to heightAtFinalHeight is (finalSupply-initialSupply)
		// these constraints allow one to solve the generic equation a*height^2+b*height+c
		BigInteger minted = BigInteger.valueOf(6L).multiply(finalSupply.subtract(config.getInitialSupply()))
			.multiply(height.multiply(height).subtract(BigInteger.TWO.multiply(height).multiply(heightAtFinalSupply)).add(heightAtFinalSupply.multiply(heightAtFinalSupply)))
			.divide(heightAtFinalSupply.multiply(heightAtFinalSupply.add(BigInteger.ONE)).multiply(BigInteger.TWO.multiply(heightAtFinalSupply).add(BigInteger.ONE)));

		// we guarantee to reach the final supply, exactly; this is needed because the computation of the minted coins
		// has approximations (it is an integral computation), therefore at the end we add coins until we reach the final supply
		if (minted.signum() > 0) {
			BigInteger currentSupply = getCurrentSupply(validators);
			BigInteger extra = finalSupply.subtract(currentSupply.add(minted));
			if (extra.signum() < 0)
				minted = minted.add(extra);
		}

		return minted;
	}

	/**
	 * Writes in this transformation the given transaction for the given transaction reference.
	 * 
	 * @param reference the reference of the transaction
	 * @param request the request of the transaction
	 * @param response the response of the transaction
	 */
	private void setTransaction(TransactionReference reference, TransactionRequest<?> request, TransactionResponse response) {
		deltaTransactions.put(reference, Transactions.of(request, response));
		deliveredTransactions.add(reference);
	}

	/**
	 * Yields the current total supply of the node, from its validators object.
	 * 
	 * @param validators the reference to the validators object of the node; this is assumed to
	 *                   actually refer to a validators object
	 * @return the total supply
	 */
	private BigInteger getCurrentSupply(StorageReference validators) {
		try {
			return getBigIntegerField(validators, FieldSignatures.ABSTRACT_VALIDATORS_CURRENT_SUPPLY_FIELD);
		}
		catch (UnknownReferenceException | FieldNotFoundException e) {
			// since reference is assumed to refer to a validators object in store, it must exist and have a currentSupply field
			throw new LocalNodeException(e);
		}
	}

	/**
	 * Sets the history of the given object, that is,
	 * the references to the transactions that provide information about
	 * its current state, in reverse chronological order (from newest to oldest).
	 * 
	 * @param object the object whose history is set
	 * @param history the transactions that will become the history of the object,
	 *                replacing its previous history; this is in chronological order,
	 *                from newest transactions to oldest; hence the last transaction is
	 *                that when the object has been created
	 */
	private void setHistory(StorageReference object, List<TransactionReference> history) {
		deltaHistories.put(object, history.toArray(TransactionReference[]::new));
	}

	/**
	 * Mark the node as initialized. This happens for initialization requests.
	 * 
	 * @param reference the reference of the request
	 * @param request the request of the transaction that installed the manifest
	 * @param response the response of the transaction that initialized the manifest
	 */
	private void setManifest(TransactionReference reference, InitializationTransactionRequest request, InitializationTransactionResponse response) {
		this.deltaManifest = request.getManifest();
		LOGGER.info(reference + ": " + deltaManifest + " set as manifest");

		try {
			setTakamakaCode(getClassTag(deltaManifest).getJar(), request, response);
		}
		catch (UnknownReferenceException e) {
			throw new LocalNodeException("The manifest has been set but it cannot be found in store");
		}
	}

	/**
	 * Sets the takamaka code reference of the node.
	 * 
	 * @param reference the reference of the request
	 * @param request the request
	 * @param response the response of the request
	 */
	private void setTakamakaCode(TransactionReference reference, TransactionRequest<?> request, TransactionResponse response) {
		var maybeOldTakamakaCode = getTakamakaCode();

		if (maybeOldTakamakaCode.isEmpty()) {
			this.deltaTakamakaCode = reference;
			LOGGER.info(reference + ": " + reference + " set as takamakaCode");
		}
		else {
			try {
				// the reference of takamakaCode remains unchanged, but its request/response pair gets updated
				replaceResponse(maybeOldTakamakaCode.get(), request, response);
			}
			catch (UnknownReferenceException e) {
				throw new LocalNodeException("Cannot find the old Takamaka code to replace", e);
			}

			LOGGER.info(reference + ": updated the jar bound to takamakaCode");
		}
	}

	/*
	 * Determine if the given response might change the value of some consensus parameter.
	 * 
	 * @param response the response
	 * @param classLoader the class loader used to build the response
	 * @return true if the response changes the value of some consensus parameters
	 */
	private boolean consensusParametersMightHaveChanged(TransactionResponse response, TakamakaClassLoader classLoader) {
		if (response instanceof InitializationTransactionResponse)
			return true;
		// we check if there are events of type ConsensusUpdate triggered by the manifest, validators, gas station or versions
		else if (response instanceof TransactionResponseWithEvents trwe && trwe.hasEvents()) {
			Optional<StorageReference> maybeManifest = getManifest();
	
			if (maybeManifest.isPresent()) {
				var manifest = maybeManifest.get();
				StorageReference validators = getValidators().orElseThrow(() -> new LocalNodeException("The manifest is set but the validators are not set"));
				StorageReference versions = getVersions().orElseThrow(() -> new LocalNodeException("The manifest is set but the versions are not set"));
				StorageReference gasStation = getGasStation().orElseThrow(() -> new LocalNodeException("The manifest is set but the gas station is not set"));

				for (var event: trwe.getEvents().toArray(StorageReference[]::new))
					if (isConsensusUpdateEvent(event, classLoader)) {
						StorageReference creator = getCreatorOfEvent(event);
						if (creator.equals(manifest) || creator.equals(validators) || creator.equals(gasStation) || creator.equals(versions))
							return true;
					}
			}
		}
	
		return false;
	}

	/**
	 * Checks if the given reference refers to a consensus update event. It assumes that the
	 * reference is actually in store.
	 * 
	 * @param event the reference to the event; this is assumed to be in store
	 * @param classLoader the class loader
	 * @return true if and only if that condition holds
	 */
	private boolean isConsensusUpdateEvent(StorageReference event, TakamakaClassLoader classLoader) {
		try {
			return classLoader.isConsensusUpdateEvent(getClassName(event));
		}
		catch (UnknownReferenceException e) {
			throw new LocalNodeException("Event " + event + " is not an object in store", e);
		}
		catch (ClassNotFoundException e) {
			// this event was created with this same classloader so we must find its class
			throw new LocalNodeException("Event " + event + " has an unknown class", e);
		}
	}

	/**
	 * Determines if the given response might change the gas price.
	 * 
	 * @param response the response
	 * @param classLoader the class loader used to build the response
	 * @return true if the response changes the gas price
	 */
	private boolean gasPriceMightHaveChanged(TransactionResponse response, TakamakaClassLoader classLoader) {
		if (response instanceof InitializationTransactionResponse)
			return true;
		else if (response instanceof TransactionResponseWithEvents trwe && trwe.hasEvents()) {
			Optional<StorageReference> maybeManifest = getManifest();
			
			if (maybeManifest.isPresent()) {
				StorageReference gasStation = getGasStation().orElseThrow(() -> new LocalNodeException("The manifest is set but the gas station is not set"));

				for (var event: trwe.getEvents().toArray(StorageReference[]::new))
					if (isGasPriceUpdateEvent(event, classLoader) && getCreatorOfEvent(event).equals(gasStation))
						return true;
			}
		}

		return false;
	}

	private boolean isGasPriceUpdateEvent(StorageReference event, TakamakaClassLoader classLoader) {
		try {
			return classLoader.isGasPriceUpdateEvent(getClassName(event));
		}
		catch (UnknownReferenceException e) {
			throw new LocalNodeException("Event " + event + " is not an object in store", e);
		}
		catch (ClassNotFoundException e) {
			throw new LocalNodeException("Event " + event + " has an unknown class", e);
		}
	}

	private boolean manifestMightHaveChanged(TransactionResponse response) {
		return response instanceof InitializationTransactionResponse;
	}

	private boolean jarForTakamakaCodeMightHaveBeenReplaced(TransactionRequest<?> request) {
		return request instanceof JarStoreInitialTransactionRequest jsitr && jsitr.jarShouldBeSetAsTakamakaCode();
	}

	/**
	 * Takes note that a new transaction has been delivered. This transaction is not a {@code @@View} transaction.
	 * 
	 * @param request the request of the transaction
	 * @param response the response computed for {@code request}
	 */
	private void takeNoteForNextReward(TransactionRequest<?> request, TransactionResponse response) {
		if (!(request instanceof SystemTransactionRequest) && response instanceof NonInitialTransactionResponse responseAsNonInitial) {
			BigInteger gasConsumedButPenalty = responseAsNonInitial.getGasConsumedForCPU()
				.add(responseAsNonInitial.getGasConsumedForStorage())
				.add(responseAsNonInitial.getGasConsumedForRAM());

			gasConsumed = gasConsumed.add(gasConsumedButPenalty);

			BigInteger gasConsumedTotal = gasConsumedButPenalty;
			if (response instanceof FailedTransactionResponse ftr)
				gasConsumedTotal = gasConsumedTotal.add(ftr.getGasConsumedForPenalty());

			if (!(request instanceof NonInitialTransactionRequest<?> nitr))
				throw new LocalNodeException("A non-initial transaction response has been computed for an initial transaction request of class " + request.getClass().getSimpleName());

			reward = reward.add(gasConsumedTotal.multiply(nitr.getGasPrice()));
		}
	}

	/**
	 * Pushes the result of executing a successful Hotmoka request.
	 * This method assumes that the given request was not already present in the store.
	 * 
	 * @param reference the reference of the request
	 * @param request the request of the transaction
	 * @param response the response of the transaction
	 */
	private void push(TransactionReference reference, TransactionRequest<?> request, TransactionResponse response) {
		if (response instanceof TransactionResponseWithUpdates trwu) {
			setTransaction(reference, request, trwu);
			expandHistory(reference, trwu);
	
			if (response instanceof GameteCreationTransactionResponse gctr)
				LOGGER.info(reference + ": " + gctr.getGamete() + " created as gamete");
		}
		else if (response instanceof JarStoreInitialTransactionResponse) {
			if (request instanceof JarStoreInitialTransactionRequest jsitr) {
				setTransaction(reference, request, response);

				if (jsitr.jarShouldBeSetAsTakamakaCode())
					setTakamakaCode(reference, request, response);
			}
			else
				throw new LocalNodeException("Trying to install an initial jar with a request of class " + request.getClass().getSimpleName());
		}
		else if (response instanceof InitializationTransactionResponse itResponce) {
			if (request instanceof InitializationTransactionRequest itr) {
				setTransaction(reference, request, response);
				setManifest(reference, itr, itResponce);
				LOGGER.info(reference + ": the node has been initialized");
			}
			else
				throw new LocalNodeException("Trying to initialize the node with a request of class " + request.getClass().getSimpleName());
		}
		else
			setTransaction(reference, request, response);
	}

	/**
	 * Process the updates contained in the given response, expanding the history of the affected objects.
	 * 
	 * @param reference the transaction that has generated the given response
	 * @param response the response
	 */
	private void expandHistory(TransactionReference reference, TransactionResponseWithUpdates response) {
		// we collect the storage references that have been updated in the response; for each of them,
		// we fetch the list of the transaction references that affected them in the past, we add the new transaction reference
		// in front of such lists and store back the updated lists, replacing the old ones
		response.getUpdates()
			.map(Update::getObject)
			.distinct()
			.forEachOrdered(object -> setHistory(object, simplifiedHistory(object, reference, response.getUpdates())));
	}

	/**
	 * Adds the given transaction reference to the history of the given object and yields the simplified
	 * history. Simplification means that some elements of the previous history might not be useful anymore,
	 * since they get shadowed by the updates in the added transaction reference. This occurs when the values
	 * of some fields are updated in {@code added} and the useless old history element provided only values
	 * for the newly updated fields.
	 * 
	 * @param objectUpdatedInResponse the object whose history is being simplified
	 * @param added the transaction reference to add in front of the history of {@code object}
	 * @param addedUpdates the updates generated in {@code added}
	 * @return the simplified history, with {@code added} in front followed by a subset of the old history
	 */
	private List<TransactionReference> simplifiedHistory(StorageReference objectUpdatedInResponse, TransactionReference added, Stream<Update> addedUpdates) {
		// if the object has been created at the added transaction, that is its history
		if (objectUpdatedInResponse.getTransaction().equals(added))
			return List.of(added);

		Stream<TransactionReference> old;

		try {
			old = getHistory(objectUpdatedInResponse);
		}
		catch (UnknownReferenceException e) {
			// the object was created before this transaction: it must have a history or otherwise the store is corrupted
			throw new LocalNodeException("The computed response reports a modified object that is not in store", e);
		}

		// we trace the set of updates that are already covered by previous transactions, so that
		// subsequent history elements might become unnecessary, since they do not add any yet uncovered update
		Set<Update> covered = addedUpdates.filter(update -> update.getObject().equals(objectUpdatedInResponse)).collect(Collectors.toSet());
		var simplified = new ArrayList<TransactionReference>(10);
		simplified.add(added);
	
		var oldAsArray = old.toArray(TransactionReference[]::new);
		int lastPos = oldAsArray.length - 1;
		for (int pos = 0; pos < lastPos; pos++)
			addIfUncovered(oldAsArray[pos], objectUpdatedInResponse, covered, simplified);
	
		// the last is always useful, since it contains at least the class tag of the object
		if (lastPos >= 0)
			simplified.add(oldAsArray[lastPos]);
	
		return simplified;
	}

	/**
	 * Adds the given transaction reference to the history of the given object,
	 * if it provides updates for fields that have not yet been covered by other updates.
	 * 
	 * @param reference the transaction reference
	 * @param object the object
	 * @param covered the set of updates for the already covered fields
	 * @param history the history; this might be modified by the method, by prefixing {@code reference} at its front
	 */
	private void addIfUncovered(TransactionReference reference, StorageReference object, Set<Update> covered, List<TransactionReference> history) {
		if (getUpdates(reference).filter(update -> update.getObject().equals(object) && covered.stream().noneMatch(update::sameProperty) && covered.add(update)).count() > 0)
			history.add(reference);
	}
}