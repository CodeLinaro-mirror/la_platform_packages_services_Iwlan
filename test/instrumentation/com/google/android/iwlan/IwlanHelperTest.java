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

package com.google.android.iwlan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static com.android.dx.mockito.inline.extended.ExtendedMockito.mockitoSession;

import android.content.Context;
import android.location.Country;
import android.location.CountryDetector;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.ims.ImsManager;
import android.telephony.ims.ImsMmTelManager;
import androidx.test.platform.app.InstrumentationRegistry;
import java.net.InetAddress;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.MockitoSession;
import org.mockito.quality.Strictness;

@RunWith(JUnit4.class)
public class IwlanHelperTest {
    private static final int DEFAULT_SLOT_INDEX = 0;
    private static final int DEFAULT_SUB_ID = 1;

    @Mock private Context mMockContext;
    @Mock private TelephonyManager mMockTelephonyManager;
    @Mock private SubscriptionManager mMockSubscriptionManager;
    @Mock private SubscriptionInfo mMockSubscriptionInfo;
    private MockitoSession mStaticMockSession;

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);

        mStaticMockSession =
                mockitoSession()
                        .mockStatic(SubscriptionManager.class)
                        .strictness(Strictness.LENIENT)
                        .startMocking();

        when(mMockContext.getSystemService(TelephonyManager.class))
                .thenReturn(mMockTelephonyManager);
        when(mMockContext.getSystemService(SubscriptionManager.class))
                .thenReturn(mMockSubscriptionManager);

        when(mMockSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt()))
                .thenReturn(mMockSubscriptionInfo);
        when(mMockSubscriptionInfo.getSubscriptionId()).thenReturn(DEFAULT_SUB_ID);
        when(mMockTelephonyManager.createForSubscriptionId(anyInt()))
                .thenReturn(mMockTelephonyManager);

        IwlanCarrierConfig.resetTestConfig();
    }

    @After
    public void tearDown() {
        IwlanCarrierConfig.resetTestConfig();
        mStaticMockSession.finishMocking();
    }

    @Test
    public void testGetNaiWithCarrierFlagDisabled() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, false);

        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("311");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("580");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);

        // CarrierConfig is disabled, so should NOT override
        assertEquals("0310260123456789@nai.epc.mnc580.mcc311.3gppnetwork.org", nai);
    }

    @Test
    public void testGetNaiWithCarrierFlagEnabled() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, true);

        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("311");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("580");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);

        // CarrierConfig enabled, should override with MCC/MNC from IMSI
        assertEquals("0310260123456789@nai.epc.mnc260.mcc310.3gppnetwork.org", nai);
    }

    @Test
    public void testGetNaiWithNextReauthId() {
        byte[] nextReauthId = "dummy_reauth_id".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, nextReauthId);
        assertEquals("dummy_reauth_id", nai);
    }

    @Test
    public void testGetNaiWith2DigitMncPadded() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, false);

        String imsi = "310121234567890";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("310");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("12");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);

        // MNC "12" should be padded to "012"
        assertEquals("0310121234567890@nai.epc.mnc012.mcc310.3gppnetwork.org", nai);
    }

    @Test
    public void testGetNaiWithCarrierFlagEnabledAnd2DigitMncFromImsi() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, true);

        // IMSI: MCC=310, MNC=12 (len=2 from subInfo)
        String imsi = "310121234567890";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("311");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("12");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);

        // Derived MNC "12" from IMSI should be padded to "012"
        assertEquals("0310121234567890@nai.epc.mnc012.mcc310.3gppnetwork.org", nai);
    }

    @Test
    public void testGetNaiWithCarrierFlagEnabledAndShortImsi() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, true);

        String imsi = "310"; // Too short
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("311");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("580");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);

        // Should use MCC/MNC from subInfo because IMSI is too short to derive
        assertEquals("0310@nai.epc.mnc580.mcc311.3gppnetwork.org", nai);
    }

    @Test
    public void testGetSubIdSuccess() {
        int subId = IwlanHelper.getSubId(mMockContext, DEFAULT_SLOT_INDEX);
        assertEquals(DEFAULT_SUB_ID, subId);
    }

    @Test
    public void testGetSubIdFailure() {
        when(mMockSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt()))
                .thenReturn(null);
        int subId = IwlanHelper.getSubId(mMockContext, DEFAULT_SLOT_INDEX);
        assertEquals(SubscriptionManager.INVALID_SUBSCRIPTION_ID, subId);
    }

    @Test
    public void testGetCarrierId() {
        int expectedCarrierId = 1234;
        when(mMockTelephonyManager.getSimCarrierId()).thenReturn(expectedCarrierId);
        int carrierId = IwlanHelper.getCarrierId(mMockContext, DEFAULT_SLOT_INDEX);
        assertEquals(expectedCarrierId, carrierId);
    }

    @Test
    public void testIPAddressUtils() throws Exception {
        InetAddress ipv4 = InetAddress.getByName("192.168.1.1");
        InetAddress ipv6 = InetAddress.getByName("2001:db8::1");
        List<InetAddress> addresses = List.of(ipv4, ipv6);

        assertTrue(IwlanHelper.hasIpv4Address(addresses));
        assertTrue(IwlanHelper.hasIpv6Address(addresses));
        assertEquals(ipv4, IwlanHelper.getIpv4Address(addresses));
        assertEquals(ipv6, IwlanHelper.getIpv6Address(addresses));

        List<InetAddress> ipv4Only = List.of(ipv4);
        assertTrue(IwlanHelper.hasIpv4Address(ipv4Only));
        assertFalse(IwlanHelper.hasIpv6Address(ipv4Only));
        assertEquals(ipv4, IwlanHelper.getIpv4Address(ipv4Only));
        assertThrows(IllegalStateException.class, () -> IwlanHelper.getIpv6Address(ipv4Only));

        List<InetAddress> ipv6Only = List.of(ipv6);
        assertFalse(IwlanHelper.hasIpv4Address(ipv6Only));
        assertTrue(IwlanHelper.hasIpv6Address(ipv6Only));
        assertEquals(ipv6, IwlanHelper.getIpv6Address(ipv6Only));
        assertThrows(IllegalStateException.class, () -> IwlanHelper.getIpv4Address(ipv6Only));
    }

    @Test
    public void testIsIpv4EmbeddedIpv6Address() throws Exception {
        InetAddress embeddedIp = InetAddress.getByName("64:ff9b::192.168.1.1");
        InetAddress normalIpv6 = InetAddress.getByName("2001:db8::1");
        InetAddress ipv4 = InetAddress.getByName("192.168.1.1");

        assertTrue(IwlanHelper.isIpv4EmbeddedIpv6Address(embeddedIp));
        assertFalse(IwlanHelper.isIpv4EmbeddedIpv6Address(normalIpv6));
        assertFalse(IwlanHelper.isIpv4EmbeddedIpv6Address(ipv4));
    }

    @Test
    public void testGetAllAddressesForNetwork() throws Exception {
        ConnectivityManager mockConnectivityManager = mock(ConnectivityManager.class);
        LinkProperties mockLinkProperties = mock(LinkProperties.class);
        Network mockNetwork = mock(Network.class);

        when(mMockContext.getSystemService(ConnectivityManager.class))
                .thenReturn(mockConnectivityManager);
        when(mockConnectivityManager.getLinkProperties(mockNetwork))
                .thenReturn(mockLinkProperties);

        InetAddress ipv4 = InetAddress.getByName("192.168.1.1");
        InetAddress ipv6 = InetAddress.getByName("2001:db8::1");
        LinkAddress linkAddr4 = new LinkAddress(ipv4, 24);
        LinkAddress linkAddr6 = new LinkAddress(ipv6, 64);

        when(mockLinkProperties.getAllLinkAddresses())
                .thenReturn(List.of(linkAddr4, linkAddr6));
        when(mockLinkProperties.getNat64Prefix()).thenReturn(null);

        List<InetAddress> addresses =
                IwlanHelper.getAllAddressesForNetwork(mMockContext, mockNetwork);
        assertEquals(2, addresses.size());
        assertTrue(addresses.contains(ipv4));
        assertTrue(addresses.contains(ipv6));
    }

    @Test
    public void testIsDefaultDataSlotFalse() {
        // Mock DDS to be slot 1, so slot 0 is not DDS
        when(SubscriptionManager.getDefaultDataSubscriptionId()).thenReturn(10);
        when(SubscriptionManager.getSlotIndex(10)).thenReturn(1);

        assertFalse(IwlanHelper.isDefaultDataSlot(mMockContext, 0));
    }

    @Test
    public void testIsDefaultDataSlotTrue() {
        // Mock DDS to be slot 0
        when(SubscriptionManager.getDefaultDataSubscriptionId()).thenReturn(10);
        when(SubscriptionManager.getSlotIndex(10)).thenReturn(0);

        assertTrue(IwlanHelper.isDefaultDataSlot(mMockContext, 0));
    }

    @Test
    public void testIsDefaultDataSlotInvalid() {
        // Mock DDS to be invalid slot
        when(SubscriptionManager.getDefaultDataSubscriptionId()).thenReturn(-1);
        when(SubscriptionManager.getSlotIndex(-1)).thenReturn(SubscriptionManager.INVALID_SIM_SLOT_INDEX);

        assertFalse(IwlanHelper.isDefaultDataSlot(mMockContext, 0));
    }

    @Test
    public void testIsWfcEnabled() {
        ImsManager mockImsManager = mock(ImsManager.class);
        ImsMmTelManager mockImsMmTelManager = mock(ImsMmTelManager.class);

        when(mMockContext.getSystemService(ImsManager.class)).thenReturn(mockImsManager);
        when(mockImsManager.getImsMmTelManager(anyInt())).thenReturn(mockImsMmTelManager);
        when(mockImsMmTelManager.isVoWiFiSettingEnabled()).thenReturn(true);

        assertTrue(IwlanHelper.isWfcEnabled(mMockContext, DEFAULT_SLOT_INDEX));

        when(mockImsMmTelManager.isVoWiFiSettingEnabled()).thenReturn(false);
        assertFalse(IwlanHelper.isWfcEnabled(mMockContext, DEFAULT_SLOT_INDEX));
    }

    @Test
    public void testIsWfcEnabledWithNullImsManager() {
        when(mMockContext.getSystemService(ImsManager.class)).thenReturn(null);
        assertFalse(IwlanHelper.isWfcEnabled(mMockContext, DEFAULT_SLOT_INDEX));
    }

    @Test
    public void testIsCrossSimCallingEnabled() throws Exception {
        ImsManager mockImsManager = mock(ImsManager.class);
        ImsMmTelManager mockImsMmTelManager = mock(ImsMmTelManager.class);

        when(mMockContext.getSystemService(ImsManager.class)).thenReturn(mockImsManager);
        when(mockImsManager.getImsMmTelManager(anyInt())).thenReturn(mockImsMmTelManager);
        when(mockImsMmTelManager.isCrossSimCallingEnabled()).thenReturn(true);

        assertTrue(IwlanHelper.isCrossSimCallingEnabled(mMockContext, DEFAULT_SLOT_INDEX));

        when(mockImsMmTelManager.isCrossSimCallingEnabled()).thenReturn(false);
        assertFalse(IwlanHelper.isCrossSimCallingEnabled(mMockContext, DEFAULT_SLOT_INDEX));
    }

    @Test
    public void testIsCrossSimCallingEnabledWithNullImsManager() {
        when(mMockContext.getSystemService(ImsManager.class)).thenReturn(null);
        assertFalse(IwlanHelper.isCrossSimCallingEnabled(mMockContext, DEFAULT_SLOT_INDEX));
    }

    @Test
    public void testElapsedRealtime() {
        long time1 = IwlanHelper.elapsedRealtime();
        assertTrue(time1 >= 0);
    }

    @Test
    public void testCountryDetector() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        IwlanDataService iwlanDataService = new IwlanDataService();
        iwlanDataService.setAppContext(context);

        CountryDetector mockCountryDetector = mock(CountryDetector.class);
        Country mockCountry = mock(Country.class);

        when(mMockContext.getSystemService(CountryDetector.class)).thenReturn(mockCountryDetector);
        when(mockCountryDetector.detectCountry()).thenReturn(mockCountry);
        when(mockCountry.getCountryIso()).thenReturn("US");
        when(mockCountry.getSource()).thenReturn(Country.COUNTRY_SOURCE_NETWORK);

        IwlanHelper.startCountryDetector(mMockContext);

        assertEquals("US", IwlanHelper.getLastKnownCountryCode(context));

        when(mockCountry.getCountryIso()).thenReturn("CA");
        IwlanHelper.updateCountryCodeWhenNetworkConnected();
        assertEquals("CA", IwlanHelper.getLastKnownCountryCode(context));
    }

    @Test
    public void testGetNaiWithEmptyMccReturnsNull() {
        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("260");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithNullMncReturnsNull() {
        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("310");
        when(mMockSubscriptionInfo.getMncString()).thenReturn(null);

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithCarrierFlagEnabledAndEmptyMccNoOverride() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, true);

        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("580");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithCarrierFlagEnabledAndEmptyMncNoOverride() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, true);

        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("310");
        when(mMockSubscriptionInfo.getMncString()).thenReturn("");

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithCarrierFlagEnabledAndNullMncNoOverride() {
        IwlanCarrierConfig.putTestConfigBoolean(
                IwlanCarrierConfig.KEY_DERIVE_NAI_FROM_IMSI_BOOL, true);

        String imsi = "310260123456789";
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(imsi);
        when(mMockSubscriptionInfo.getMccString()).thenReturn("310");
        when(mMockSubscriptionInfo.getMncString()).thenReturn(null);

        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithNullImsiReturnsNull() {
        when(mMockTelephonyManager.getSubscriberId()).thenReturn(null);
        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithNullTelephonyManagerReturnsNull() {
        when(mMockContext.getSystemService(TelephonyManager.class)).thenReturn(null);
        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }

    @Test
    public void testGetNaiWithNullSubscriptionInfoReturnsNull() {
        when(mMockSubscriptionManager.getActiveSubscriptionInfoForSimSlotIndex(anyInt()))
                .thenReturn(null);
        String nai = IwlanHelper.getNai(mMockContext, DEFAULT_SLOT_INDEX, null);
        assertNull(nai);
    }
}
