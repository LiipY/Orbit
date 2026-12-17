package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitPeersTest {
    @Test
    fun beaconRoundTripAndSelfFilter() {
        val encoded = OrbitPeers.encodeBeacon(
            OrbitPeers.Beacon(
                id = "peer-b",
                name = "Workshop",
                voice = "Charon",
                port = 47803,
                seesPerson = true,
                busy = false
            )
        )
        val parsed = OrbitPeers.parseBeacon(encoded, selfId = "peer-a")
        assertEquals("peer-b", parsed?.id)
        assertEquals("Workshop", parsed?.name)
        assertEquals("Charon", parsed?.voice)
        assertEquals(47803, parsed?.port)
        assertTrue(parsed?.seesPerson == true)
        assertFalse(parsed?.busy == true)

        // Ignore own beacons and malformed payloads
        assertNull(OrbitPeers.parseBeacon(encoded, selfId = "peer-b"))
        assertNull(OrbitPeers.parseBeacon("{not json", selfId = "peer-a"))
        assertNull(OrbitPeers.parseBeacon("""{"id":"x","port":0}""", selfId = "peer-a"))
    }

    @Test
    fun audioFollowsUserBetweenOrbies() {
        // Standing in front of this Orbit: play both its own lines and the peer's lines
        assertTrue(OrbitPeers.shouldPlayLocally(localSees = true, peerSees = false, isLocalLine = true))
        assertTrue(OrbitPeers.shouldPlayLocally(localSees = true, peerSees = false, isLocalLine = false))

        // Walked over to the other Orbit: stay quiet here so the other Orbit plays both
        assertFalse(OrbitPeers.shouldPlayLocally(localSees = false, peerSees = true, isLocalLine = true))
        assertFalse(OrbitPeers.shouldPlayLocally(localSees = false, peerSees = true, isLocalLine = false))

        // Nobody visible at either Orbit: each plays only its own lines
        assertTrue(OrbitPeers.shouldPlayLocally(localSees = false, peerSees = false, isLocalLine = true))
        assertFalse(OrbitPeers.shouldPlayLocally(localSees = false, peerSees = false, isLocalLine = false))
    }

    @Test
    fun labelsDuplicateNames() {
        val peers = listOf(
            OrbitPeers.Peer("1", "Orbit", "Puck", "192.168.1.42", 47803, seesPerson = false, busy = false, lastSeen = 1L),
            OrbitPeers.Peer("2", "Orbit", "Charon", "192.168.1.87", 47803, seesPerson = true, busy = false, lastSeen = 1L),
            OrbitPeers.Peer("3", "Workshop", "Kore", "192.168.1.99", 47803, seesPerson = false, busy = false, lastSeen = 1L)
        )
        val labels = OrbitPeers.displayNames(peers, selfName = "Orbit")
        assertEquals("Orbit (Puck, .42)", labels["1"])
        assertEquals("Orbit (Charon, .87)", labels["2"])
        assertEquals("Workshop", labels["3"])
    }
}
