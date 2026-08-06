/*
 * Copyright 2026 The Android Open Source Project
 *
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
 */

package com.google.android.iwlan.epdg;

import static com.google.android.iwlan.epdg.SrvDnsResolver.QUERY_TYPE_SRV;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;

import android.net.DnsResolver;
import android.net.Network;
import android.support.annotation.NonNull;
import android.support.annotation.Nullable;
import android.util.Log;

import com.google.android.iwlan.epdg.SrvDnsResolver.SrvRecordInetAddress;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.robolectric.RobolectricTestRunner;

import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;

/**
 * Robolectric unit test suite for {@link SrvDnsResolver} verifying exception handling and error
 * propagation to user callbacks.
 */
@RunWith(RobolectricTestRunner.class)
public class SrvDnsResolverTest {
    private static final String TAG = "SrvDnsResolverRoboTest";

    private static final String TEST_QUERY = "_imaps._tcp.gmail.com";

    private static final byte[] TEST_QUERY_SRV_RESPONSE_IP_ADDRESSES = {
        82, -42, -127, -128, 0, 1, 0, 1, 0, 0, 0, 4, 6, 95, 105, 109, 97, 112, 115, 4, 95, 116, 99,
        112, 5, 103, 109, 97, 105, 108, 3, 99, 111, 109, 0, 0, 33, 0, 1, -64, 12, 0, 33, 0, 1, 0, 1,
        81, -128, 0, 22, 0, 5, 0, 0, 3, -31, 4, 105, 109, 97, 112, 5, 103, 109, 97, 105, 108, 3, 99,
        111, 109, 0, -64, 57, 0, 1, 0, 1, 0, 0, 0, 25, 0, 4, -114, -5, 2, 109, -64, 57, 0, 1, 0, 1,
        0, 0, 0, 25, 0, 4, -114, -5, 2, 108, -64, 57, 0, 28, 0, 1, 0, 0, 0, 25, 0, 16, 38, 7, -8,
        -80, 64, 35, 12, 3, 0, 0, 0, 0, 0, 0, 0, 109, -64, 57, 0, 28, 0, 1, 0, 0, 0, 25, 0, 16, 38,
        7, -8, -80, 64, 35, 12, 3, 0, 0, 0, 0, 0, 0, 0, 108
    };

    private static final byte[] TEST_QUERY_INVALID_SRV_RESPONSE = {
        3, -109, -127, -128, 0, 1, 0, 1, 0, 0, 0, 0, 6, 95, 105, 109, 97, 112, 115, 4, 95, 116, 99,
        112, 5, 103, 109, 97, 105, 108, 3, 99, 111, 109, 0, 0, 33, 0, 1, -64, 12, 0, 0, 0, 1, 0, 1,
        80, -11, 0, 22, 0, 5, 0, 0, 3, -31, 4, 105, 109, 97, 112, 5, 103, 109, 97, 105, 108, 3, 99,
        111, 109, 0
    };

    @Mock private Network mMockNetwork;
    @Mock private DnsResolver mMockDnsResolver;

    private MockedStatic<DnsResolver> mMockDnsResolverStatic;
    private final CompletableFuture<List<SrvRecordInetAddress>> mSrvDnsResult;
    private final DnsResolver.Callback<List<SrvRecordInetAddress>> mSrvDnsCb;

    public SrvDnsResolverTest() {
        mSrvDnsResult = new CompletableFuture<>();
        mSrvDnsCb =
                new DnsResolver.Callback<List<SrvRecordInetAddress>>() {
                    @Override
                    public void onAnswer(
                            @NonNull final List<SrvRecordInetAddress> answer, final int rcode) {
                        if (rcode == 0 && answer.size() != 0) {
                            mSrvDnsResult.complete(answer);
                        } else {
                            mSrvDnsResult.completeExceptionally(new UnknownHostException());
                        }
                    }

                    @Override
                    public void onError(@Nullable final DnsResolver.DnsException error) {
                        mSrvDnsResult.completeExceptionally(error);
                    }
                };
    }

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        mMockDnsResolverStatic = mockStatic(DnsResolver.class);
        mMockDnsResolverStatic.when(DnsResolver::getInstance).thenReturn(mMockDnsResolver);
    }

    @After
    public void cleanUp() throws Exception {
        if (mMockDnsResolverStatic != null) {
            mMockDnsResolverStatic.close();
        }
    }

    @Test
    public void testQuery_validHostName_returnsSrvAndIpAddressResponse()
            throws ExecutionException, InterruptedException {
        doAnswer(
                        invocation -> {
                            final Executor executor = invocation.getArgument(5);
                            final DnsResolver.Callback<byte[]> callback = invocation.getArgument(7);
                            executor.execute(
                                    () ->
                                            callback.onAnswer(
                                                    TEST_QUERY_SRV_RESPONSE_IP_ADDRESSES, 0));
                            return null;
                        })
                .when(mMockDnsResolver)
                .rawQuery(
                        any(),
                        ArgumentMatchers.eq(TEST_QUERY),
                        ArgumentMatchers.eq(DnsResolver.CLASS_IN),
                        ArgumentMatchers.eq(QUERY_TYPE_SRV),
                        anyInt(),
                        any(),
                        any(),
                        any());

        SrvDnsResolver.query(mMockNetwork, TEST_QUERY, Runnable::run, null, mSrvDnsCb);
        final List<SrvRecordInetAddress> records = mSrvDnsResult.join();

        assertEquals(4, records.size());

        SrvRecordInetAddress record = records.get(0);
        assertEquals("142.251.2.109", record.mInetAddress.getHostAddress());
        assertEquals(993, record.mPort);
    }

    @Test
    public void testQuery_invalidResponse_handledByOnError()
            throws ExecutionException, InterruptedException {
        doAnswer(
                        invocation -> {
                            final Executor executor = invocation.getArgument(5);
                            final DnsResolver.Callback<byte[]> callback = invocation.getArgument(7);
                            executor.execute(
                                    () -> callback.onAnswer(TEST_QUERY_INVALID_SRV_RESPONSE, 0));
                            return null;
                        })
                .when(mMockDnsResolver)
                .rawQuery(
                        any(),
                        ArgumentMatchers.eq(TEST_QUERY),
                        ArgumentMatchers.eq(DnsResolver.CLASS_IN),
                        ArgumentMatchers.eq(QUERY_TYPE_SRV),
                        anyInt(),
                        any(),
                        any(),
                        any());

        SrvDnsResolver.query(mMockNetwork, TEST_QUERY, Runnable::run, null, mSrvDnsCb);
        DnsResolver.DnsException exception = null;
        try {
            mSrvDnsResult.join();
        } catch (CompletionException e) {
            exception = (DnsResolver.DnsException) e.getCause();
            Log.d(TAG, e.getMessage() + e.getCause());
        }
        assertNotNull("Exception wasn't thrown!", exception);
        assertEquals(DnsResolver.ERROR_PARSE, exception.code);
    }
}
