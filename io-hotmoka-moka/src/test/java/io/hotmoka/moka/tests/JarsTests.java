/*
Copyright 2025 Fausto Spoto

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

package io.hotmoka.moka.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.nio.file.Paths;

import org.jboss.shrinkwrap.resolver.api.maven.Maven;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.hotmoka.moka.JarsInstallOutputs;
import io.hotmoka.moka.JarsVerifyOutputs;
import io.hotmoka.moka.Moka;
import io.hotmoka.node.MethodSignatures;
import io.hotmoka.node.StorageTypes;
import io.hotmoka.node.TransactionRequests;
import io.hotmoka.node.local.UnknownTypeException;
import io.hotmoka.node.local.VerificationException;
import io.hotmoka.verification.api.VerificationError;
import io.takamaka.code.constants.Constants;

/**
 * Tests for the moka jars commands.
 */
public class JarsTests extends AbstractMokaTestWithNode {

	@Test
	@DisplayName("[moka jars verify] the verification of a jar without errors terminates without errors")
	public void verifyJarWorksIfNoErrors(@TempDir Path dir) throws Exception {
		var examplesBasic = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basic.jar");
		var examplesBasicDependency = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basicdependency.jar");
		var takamakaCode = Maven.resolver().resolve("io.hotmoka:io-takamaka-code:" + Constants.TAKAMAKA_VERSION).withoutTransitivity().asSingleFile().toPath();
		var actual = JarsVerifyOutputs.from(Moka.jarsVerify(examplesBasic + " --libs " + examplesBasicDependency + " --libs " + takamakaCode + " --json"));
		assertTrue(actual.getErrors().count() == 0);
	}

	@Test
	@DisplayName("[moka jars verify] the verification of a jar with errors terminates with errors")
	public void verifyJarWorksIfErrors(@TempDir Path dir) throws Exception {
		var callerNotOnThis = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-callernotonthis.jar");
		var takamakaCode = Maven.resolver().resolve("io.hotmoka:io-takamaka-code:" + Constants.TAKAMAKA_VERSION).withoutTransitivity().asSingleFile().toPath();
		var actual = JarsVerifyOutputs.from(Moka.jarsVerify(callerNotOnThis + " --libs " + takamakaCode + " --json"));
		assertTrue(actual.getErrors().count() == 1);
		VerificationError error = actual.getErrors().findFirst().get();
		assertEquals("io/hotmoka/examples/errors/callernotonthis/C.java:30", error.getWhere());
		assertEquals("caller() can only be called on \"this\"", error.getMessage());
	}

	@Test
	@DisplayName("[moka jars instrument] the instrumentation of a jar without errors terminates without errors")
	public void instrumentJarWorksIfNoErrors(@TempDir Path dir) throws Exception {
		var examplesBasic = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basic.jar");
		var examplesBasicDependency = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basicdependency.jar");
		var takamakaCode = Maven.resolver().resolve("io.hotmoka:io-takamaka-code:" + Constants.TAKAMAKA_VERSION).withoutTransitivity().asSingleFile().toPath();
		Path instrumented = dir.resolve("basic-instrumented.jar");
		Moka.jarsInstrument(examplesBasic + " " + instrumented + " --libs " + examplesBasicDependency + " --libs " + takamakaCode + " --json");
		// no exceptions
	}

	@Test
	@DisplayName("[moka jars install] the installation of a jar without errors works correctly")
	public void installJarWorksIfNoErrors() throws Exception {
		var examplesBasic = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basic.jar");
		var examplesBasicDependency = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basicdependency.jar");

		// we install basicdependency.jar first, letting the gamete pay; no libs, therefore takamakaCode will be added by default
		var basicDependencyInstallOutput = JarsInstallOutputs.from(Moka.jarsInstall(examplesBasicDependency + " --payer " + gamete + " --password-of-payer=" + passwordOfGamete + " --json --dir=" + dir + " --uri=ws://localhost:" + PORT));

		// then we install basic.jar, letting the gamete pay; we provide basicdependency.jar as dependency
		var basicInstallOutput = JarsInstallOutputs.from(Moka.jarsInstall(examplesBasic + " --payer " + gamete + " --password-of-payer=" + passwordOfGamete + " --libs=" + basicDependencyInstallOutput.getTransaction() + " --json --dir=" + dir + " --uri=ws://localhost:" + PORT));

		// the jar has been actually installed
		assertTrue(basicInstallOutput.getJar().isPresent());

		// finally we can call a static method without errors
		node.runStaticMethodCallTransaction(TransactionRequests.staticViewMethodCall(gamete, _200_000, basicInstallOutput.getJar().get(), MethodSignatures.ofVoid(StorageTypes.classNamed("io.hotmoka.examples.basic.Sub"), "ms")));
	}

	@Test
	@DisplayName("[moka jars install] the installation of a jar with --init in an already initialized node fails")
	public void installJarWithInitFailsIfNodeAlreadyInitialized() throws Exception {
		var takamakaCode = Maven.resolver().resolve("io.hotmoka:io-takamaka-code:" + Constants.TAKAMAKA_VERSION).withoutTransitivity().asSingleFile().toPath();

		// we install the takamaka Code jar
		var takamakaCodeInstallOutput = JarsInstallOutputs.from(Moka.jarsInstall(takamakaCode + " --init --set-as-takamaka-code --json --uri=ws://localhost:" + PORT));

		// the jar has not been actually installed
		assertTrue(takamakaCodeInstallOutput.getJar().isEmpty());

		// there has been an error
		assertTrue(takamakaCodeInstallOutput.getErrorMessage().get().contains("already initialized node"));
	}

	@Test
	@DisplayName("[moka jars install] the installation of a jar missing a dependency throws a TransactionException")
	public void installJarFailsIfDependencyIsMissingErrors() throws Exception {
		var examplesBasic = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-basic.jar");

		// we try to install basic.jar, letting the gamete pay; we do not provide basicdependency.jar as dependency, therefore this will fail
		var basicInstallOutput = JarsInstallOutputs.from(Moka.jarsInstall(examplesBasic + " --payer=" + gamete + " --password-of-payer=" + passwordOfGamete + " --json --dir=" + dir + " --uri=ws://localhost:" + PORT));
		assertTrue(basicInstallOutput.getErrorMessage().isPresent() && basicInstallOutput.getErrorMessage().get().startsWith(UnknownTypeException.class.getName()));
	}

	@Test
	@DisplayName("[moka jars install] the installation of an illegal jar throws a TransactionException")
	public void installJarFailsIfCodeIsIllegal() throws Exception {
		var illegalJar = Paths.get("../io-hotmoka-examples/target/io-hotmoka-examples-" + io.hotmoka.constants.Constants.HOTMOKA_VERSION + "-illegalcalltofromcontract1.jar");

		// we try to install basic.jar, letting the gamete pay; we do not provide basicdependency.jar as dependency, therefore this will fail
		var illegalJarInstallOutput = JarsInstallOutputs.from(Moka.jarsInstall(illegalJar + " --payer=" + gamete + " --password-of-payer=" + passwordOfGamete + " --json --dir=" + dir + " --uri=ws://localhost:" + PORT));
		assertTrue(illegalJarInstallOutput.getErrorMessage().isPresent() && illegalJarInstallOutput.getErrorMessage().get().startsWith(VerificationException.class.getName()));
	}
}