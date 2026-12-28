/*-
 * #%L
 * OfficeFrame
 * %%
 * Copyright (C) 2005 - 2020 Daniel Sagenschneider
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

package net.officefloor.frame.impl.execute.executive;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.api.executive.ExecutiveStartContext;
import net.officefloor.frame.internal.structure.OfficeManager;

/**
 * Tests the scheduling of the {@link DefaultExecutive}.
 * 
 * @author Daniel Sagenschneider
 */
public class DefaultExecutiveScheduleTest {

	/**
	 * Ensure a delayed process that blocks does not stall further scheduling
	 * (delayed processes, time outs, clocks).
	 */
	@Test
	public void blockingDelayedProcessDoesNotStallScheduling() throws Exception {
		DefaultExecutive executive = new DefaultExecutive();
		executive.startManaging((ExecutiveStartContext) Proxy.newProxyInstance(this.getClass().getClassLoader(),
				new Class[] { ExecutiveStartContext.class }, (proxy, method, args) -> new OfficeManager[0]));
		CountDownLatch release = new CountDownLatch(1);
		try {

			// Delayed process that blocks
			CountDownLatch blocked = new CountDownLatch(1);
			executive.schedule(null, 1, () -> {
				blocked.countDown();
				try {
					release.await(20, TimeUnit.SECONDS);
				} catch (InterruptedException ex) {
					// carry on to complete
				}
			});
			assertTrue(blocked.await(3, TimeUnit.SECONDS), "Delayed process should be run");

			// Further delayed process and background scheduling should run
			CountDownLatch process = new CountDownLatch(1);
			CountDownLatch background = new CountDownLatch(1);
			executive.schedule(null, 1, () -> process.countDown());
			executive.schedule(1, () -> background.countDown());
			assertTrue(background.await(3, TimeUnit.SECONDS), "Background should run while delayed process blocks");
			assertTrue(process.await(3, TimeUnit.SECONDS), "Process should run while another delayed process blocks");

		} finally {
			release.countDown();
			executive.stopManaging();
		}
	}

}
