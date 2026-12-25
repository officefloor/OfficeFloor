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

package net.officefloor.frame.impl.execute.asset;

import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.impl.execute.job.FunctionLoopImpl;
import net.officefloor.frame.internal.structure.Asset;
import net.officefloor.frame.internal.structure.AssetLatch;
import net.officefloor.frame.internal.structure.CheckAssetContext;
import net.officefloor.frame.internal.structure.ProcessState;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.mocks.MockUtil;

/**
 * Measures registering/unregistering {@link AssetLatch} instances with the
 * {@link AssetManagerImpl} by many threads (as occurs for each wait on an
 * {@link Asset} and its release).
 * <p>
 * This reports the measure (line starting <code>MEASURE</code>) and only
 * asserts no failure.
 *
 * @author Daniel Sagenschneider
 */
public class AssetManagerContentionTest {

	@Test
	public void registerUnregisterByManyThreads() throws Exception {
		final int threadCount = 8;
		final int cycles = Integer.getInteger("officefloor.measure.latch.count", 100_000);

		// Create the asset manager
		ProcessState managingProcess = MockUtil.createProcessState();
		AssetManagerImpl assetManager = new AssetManagerImpl(managingProcess, new MonitorClockImpl(),
				new FunctionLoopImpl(null));

		// Register and unregister by many threads
		CountDownLatch start = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread[] threads = new Thread[threadCount];
		for (int t = 0; t < threads.length; t++) {
			threads[t] = new Thread(() -> {
				try {
					ThreadState threadState = MockUtil.createProcessState().getMainThreadState();
					AssetLatchImpl latch = (AssetLatchImpl) assetManager.createAssetLatch(new Asset() {

						@Override
						public ThreadState getOwningThreadState() {
							return threadState;
						}

						@Override
						public void checkOnAsset(CheckAssetContext context) {
						}
					});
					start.await();
					for (int i = 0; i < cycles; i++) {
						assetManager.registerAssetLatch(latch);
						assetManager.unregisterAssetLatch(latch);
					}
				} catch (Throwable ex) {
					failure.compareAndSet(null, ex);
				}
			});
			threads[t].start();
		}
		long startTime = System.nanoTime();
		start.countDown();
		for (Thread thread : threads) {
			thread.join();
		}
		long nanos = System.nanoTime() - startTime;
		assertNull(failure.get(), "Should be no failure");
		System.out.println("MEASURE AssetManager register/unregister by " + threadCount + " threads: "
				+ (nanos / cycles) + " ns per register/unregister (wall time of all threads / cycles of one thread)");
	}

}
