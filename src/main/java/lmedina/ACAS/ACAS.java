//Simple Test file to have a car indefinently drive around the track
package lmedina.ACAS;

import de.adesso.anki.AnkiConnector;
import de.adesso.anki.MessageListener;
import de.adesso.anki.Vehicle;

import de.adesso.anki.messages.*;
import de.adesso.anki.messages.LightsPatternMessage.LightConfig;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import de.adesso.anki.roadmap.Roadmap;
import de.adesso.anki.RoadmapScanner;
import de.adesso.anki.roadmap.roadpieces.FinishRoadpiece;
import de.adesso.anki.roadmap.roadpieces.IntersectionRoadpiece;
import de.adesso.anki.roadmap.roadpieces.Roadpiece;
import lmedina.ACAS.UDPTest;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Random;
import lmedina.ACAS.collisionprotcols.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simple Program to make the cars move around the track indefinently
 * 
 * @author Luis Medina (lmedina@oswego.edu)
 * @since 09-26-2026
 */

public class ACAS {

    public static final String RESET = "\u001B[0m";
    public static final String BLACK = "\u001B[30m";
    public static final String RED = "\u001B[31m";
    public static final String GREEN = "\u001B[32m";
    public static final String YELLOW = "\u001B[33m";
    public static final String PURPLE = "\u001B[35m";
    public static final String CYAN = "\u001B[36m";
    public static final String WHITE = "\u001B[37m";

    public static int lapCount = 0;
    public RoadmapScanner rms;
    public Roadmap roadmap;

    public static AnkiConnector anki = null;
    public static UDPTest udpnode = null;
    public static VehicleData block = new VehicleData();
    public static boolean finishLineSwitch = true;

    public static int roadmapIndex;
    public static ArrayList<Integer> roadpieces;

    // this is so I can check whent the car transitions to a new piece
    public static int currentPiece;
    public static int prevPiece;
    public static int maxRoadsize;
    // roadmapIndex = the SLOT of v.getRoadmap() the car is on (0..lapLength-1). Unlike a piece ID, a slot is unique.
    // It is only trustworthy while lapSynced is true: set when we see the finish line (34, the one unique piece),
    // cleared if our index ever contradicts what the car reports.
    public static boolean lapSynced = false;
    public static int lapLength = 0;   // pieces in one lap = (position of 34 in the saved roadmap) + 1

    public static void main(String[] args) throws InterruptedException {
        System.out.println("Launching connector...");
        try {
            anki = new AnkiConnector("192.168.10.102");
        } catch (IOException ioe) {
            System.out.println(RED + "Error connecting to server. Is it running? 1:19PM" + RESET);
            System.out.println("Exiting.");
            System.exit(0);
        }
        System.out.print(GREEN + "looking for cars..." + RESET);
        List<Vehicle> vehicles = anki.findVehicles();

        if (vehicles.isEmpty()) {
            System.out.println(" NO CARS FOUND. I guess that means we're done.");

        } else {
            System.out.println(" FOUND " + vehicles.size() + " CARS!");
            System.out.println(" Now connecting to and doing stuff to your cars.");

            Iterator<Vehicle> iter = vehicles.iterator();
            while (iter.hasNext()) {
                Vehicle v = iter.next();
                if (v.getAdvertisement().isCharging()) {
                    System.out.println("Skipping " + v + " because it is charging.");
                    continue;
                }
                ACAS act = new ACAS(v);
                act.run();
            }
        }

        System.out.println(vehicles.size());
        anki.close();
        System.out.println("Test complete.");
        System.exit(0);
    }

    private Vehicle v;
    public long interval = 10;
    private int cruiseSpeed = 400; // the speed we resume to after waiting at an intersection (set in run())

    // public TurnMessage uturn = new TurnMessage(3,1);

    public ACAS(Vehicle v) {
        this.v = v;
    }

    public static void droneUpdate(Vehicle v) {
        System.out.println("Vehicle Advertisement Data:");
        System.out.println("Hi it's Luis! 20:34PM");
        System.out.println("   " + v);
        System.out.println("      ID: " + v.getAdvertisement().getIdentifier());
        System.out.println("      Model: " + v.getAdvertisement().getModel());
        System.out.println("      Model ID: " + v.getAdvertisement().getModelId());
        System.out.println("      Product ID: " + v.getAdvertisement().getProductId());
        System.out.println("      Address: " + v.getAddress());
        System.out.println("      Color: " + v.getColor());
        System.out.println("      charging? " + v.getAdvertisement().isCharging());

    }

    public void run() throws InterruptedException {
        System.out.println("\nConnecting to " + v + " @ " + v.getAddress());
        v.connect();
        droneUpdate(v);

        // int finishLineId = FinishRoadpiece.ROADPIECE_IDS[0];

        System.out.print("   Connected. Setting SDK mode..."); // always set the SDK mode FIRST!
        v.sendMessage(new SdkModeMessage());
        System.out.println(" done.");

        System.out.print("   Sending ping...");
        // we have to set up a response handler first, in order to handle async
        // responses
        PingResponseHandler prh = new PingResponseHandler();
        // now we tell the car, who is listening to the replies
        v.addMessageListener(PingResponseMessage.class, prh);
        // now we can actually send it.
        v.sendMessage(new PingRequestMessage());
        prh.pingSentAt = System.currentTimeMillis();
        System.out.print(" sent. Waiting at most 10secs for ping...");
        long timeout = 10000;
        while (!prh.pingReceived && timeout > 0) {
            Thread.sleep(interval);
            timeout -= interval;
        }
        this.interval = prh.roundTrip;
        System.out.println(" Roundtrip: " + prh.roundTrip + " msec.");

        System.out.println("   Sending asynchronous Battery Level Request. Response will come eventually.");
        BatteryLevelResponseHandler blrh = new BatteryLevelResponseHandler();
        // works just like a Ping Request
        v.addMessageListener(BatteryLevelResponseMessage.class, blrh);
        v.sendMessage(new BatteryLevelRequestMessage());

        System.out.println("   Flashing lights...");
        // Lights require configurations. So first construct a lights configuration,
        // then add it to the lights pattern message, then send the message. No handler
        // required.
        LightConfig tailLight = new LightConfig(LightsPatternMessage.LightChannel.TAIL,
                LightsPatternMessage.LightEffect.STROBE, 0, 0, 0);
        LightConfig Engine = new LightConfig(LightsPatternMessage.LightChannel.ENGINE_GREEN,
                LightsPatternMessage.LightEffect.STROBE, 160, 0, 0);

        LightsPatternMessage lpm = new LightsPatternMessage();
        lpm.add(tailLight);

        v.sendMessage(lpm);
        // we should sleep for at least some factor of the ping roundtrip to give the
        // Vehicle time to set the lights
        Thread.sleep(interval * 10);

        System.out.println("   Setting Speed...");
        // Speed is easy. Just tell the car how fast to go and how quickly to
        // accelerate.
        Random rand = new Random();
        int speed = ThreadLocalRandom.current().nextInt(300, 501);
        v.sendMessage(new SetSpeedMessage(speed, speed));
        cruiseSpeed = speed;

        System.out.println("Driving to Around the track...");
        // Use the sensor on the bottom to check the road pieces. This is like a
        // response/request, but will
        // update whenever there's a new value.

        // Message Handlers
        // TurnMessage uturn = new TurnMessage(3,1);

        // SetOffsetFromRoadCenterMessage offset = new SetOffsetFromRoadCenterMessage();
        // v.sendMessage(offset);
        // ChangeLaneMessage clm = new ChangeLaneMessage(90, 100, 100);

        int count = 0;

        // Cars need to check if there's a roadmap in my local data if there is onge
        // grab it and skip scanning the roadmap

        System.out.print(PURPLE + "Going to start scanning track..." + RESET);
        RoadmapScanner rms = new RoadmapScanner(v);
        System.out.println(YELLOW + "We are going to scan the roadmap" + RESET);
        rms.startScanning();
        while (!rms.isComplete()) {
            Thread.sleep(interval);
        }
        System.out.println(YELLOW + " complete. Stopping." + RESET);
        rms.stopScanning();
        System.out.println(rms.isComplete());
        v.saveRoadmap(rms.getPieceIDs());
        // The scanner rotates the roadmap so the finish line (34) is the LAST piece of the lap. Anything the scanner
        // keeps appending after that (the "it keeps going" bug) sits behind it, so this is the real lap length.
        lapLength = v.getRoadmap().indexOf(FinishRoadpiece.ROADPIECE_IDS[0]) + 1;
        System.out.println(YELLOW + "Lap length: " + lapLength + " pieces" + RESET);
        // List<Roadpiece> vehicleMap = roadmap.toList();
        // System.out.println("Map Size: "+vehicleMap.size());

        try {
            udpnode = new UDPTest(v, (from, data) -> System.out.println("[" + from + "] " + data));
        } catch (Exception e) {
            e.printStackTrace();
        }
        ACASHandler acasHandler = new ACASHandler(v);
        v.addMessageListener(LocalizationPositionUpdateMessage.class, acasHandler);
        // The same message the scanner used to build the map: one per transition bar, i.e. exactly once per piece boundary
        v.addMessageListener(LocalizationTransitionUpdateMessage.class, acasHandler::onTransition);
        v.sendMessage(new LocalizationPositionUpdateMessage());

        // We will be using the Arraylist of roadpieces as our lookahead feature to
        // predict collision because the integers already work with the system in place

        // block.setCarRoadpiece(51);
        // block.setCarOffset(28.0f);
        // block.setCarSpeed(0);

        while (!acasHandler.stop) {

            // A stopped car may not send position updates, so the handler can't be what wakes it up.
            // This loop already ticks every `interval` ms, so we use it to release a car waiting at an intersection.
            acasHandler.releaseIfClear();
            acasHandler.purgeStale();   // forget cars that went quiet
            acasHandler.heartbeat();    // keep telling others we are here, even while stopped

            // System.out.println(counting);

            Thread.sleep(interval);
            // counting++;

        }

        // v.sendMessage(TurnMessage(3, 0))

        // v.sendMessage(new SetSpeedMessage(0, 12300));
        // v.disconnect();
        // System.out.println("Disconnected from " + v);
    }

    /**
     * Handles the response from the vehicle from the PingRequfestMessage.
     * We need handler classes because responses from the vehicles are asynchronous.
     * Sets a received flag to true and computes the roundtrip time.
     */
    private class PingResponseHandler implements MessageListener<PingResponseMessage> {
        private boolean pingReceived = false;
        private long pingSentAt = System.currentTimeMillis();
        private long roundTrip = -1;

        @Override
        public void messageReceived(PingResponseMessage m) {
            this.pingReceived = true;
            this.roundTrip = System.currentTimeMillis() - pingSentAt;
        }
    }

    /**
     * Handles the response from the vehicle from the BatteryLevelRequestMessage.
     * Updates the battery level whenever a BatteryLEvelRequestMessage is sent.
     */
    private class BatteryLevelResponseHandler implements MessageListener<BatteryLevelResponseMessage> {
        private int batt_level;

        @Override
        public void messageReceived(BatteryLevelResponseMessage m) {
            this.batt_level = m.getBatteryLevel();
            System.out.println("   Battery Level is: " + this.batt_level + " mV");
        }
    }

    /**
     * Handles the response from the vehicle on which road piece the vehicle is
     * and sets a stop flag to true if it's the finish line.
     */
    private class ACASHandler implements MessageListener<LocalizationPositionUpdateMessage> {
        private int finishLineId = FinishRoadpiece.ROADPIECE_IDS[0];
        private boolean stop = false;
        private Vehicle v;
        private TurnMessage uturn = new TurnMessage(3, 1);
        private ChangeLaneMessage clm = new ChangeLaneMessage(-68, 600, 600);
        // private ChangeLaneMessage moveFourthLane = new ChangeLaneMessage(68, 100,
        // 100);

        public ACASHandler(Vehicle v) {
            this.v = v;
        }

        // ------------------------------------------------------------------
        // Intersection control
        // Checking whether a car is ON the intersection is too late to warn anyone: two cars that arrive
        // together both see it empty. So a car also CLAIMS the intersection while it is on the piece right
        // before it. When claims overlap, every car applies the same rule to the same shared data (each
        // car's slot and direction, which everyone already broadcasts), so they all reach the same answer
        // without negotiating:
        //   1. the car closer to the intersection goes first
        //   2. on a tie, the car with the smaller UDP id goes first
        // Cars in the same line (same direction, same entry) aren't crossing paths: that's the rear-end protocol's job.
        // Piece 10 is the only intersection ID, so matching on the ID is safe here.
        // ------------------------------------------------------------------
        private final int INTERSECTION_ID = IntersectionRoadpiece.ROADPIECE_IDS[0]; // 10
        // How many pieces ahead (along my direction of travel) the rear end / front end checks look.
        // 0 = same piece only, 1 = same piece + the next one, and so on.
        private final int LOOKAHEAD = 1;
        private final long HOLD_TIMEOUT_MS = 6000;  // failsafe: never wait forever on a stale entry
        private final int CLAIM_RANGE = 1;          // a car claims the intersection when it is on it (0) or one piece before it (1)
        private volatile boolean holding = false;
        private long holdStartedAt = 0;

        private int wrap(int i) {
            return Math.floorMod(i, lapLength);
        }

        /** How many slots ahead of me (in my direction) is another car? 0 = same piece. -1 = can't tell. */
        private int piecesAhead(VehicleData other) {
            if (!lapSynced || other.getRoadmapIndex() < 0 || other.getLap() != lapLength) return -1;
            int diff = other.getRoadmapIndex() - roadmapIndex;
            return wrap(v.getDirection() ? -diff : diff);
        }

        /**
         * The car sends one of these every time it crosses a piece boundary, whatever the piece IDs are.
         * That is what makes two neighbouring pieces with the same ID countable: an ID *change* can't see them.
         */
        public synchronized void onTransition(LocalizationTransitionUpdateMessage t) {
            if (!lapSynced) return;                              // not anchored yet
            roadmapIndex = wrap(roadmapIndex + (v.getDirection() ? -1 : 1));
        }

        /**
         * Safety net: the piece the car reports must match the piece our slot says. If not, look a couple of
         * slots around (we may have missed or double counted a transition) and snap to the nearest match.
         * If nothing nearby matches we are lost, so stop trusting the index until the next finish line.
         * Only slots right next to where we think we are are searched, so duplicates elsewhere can't match.
         */
        private void verifyIndex(int reportedId) {
            List<Integer> map = v.getRoadmap();
            if (map.get(roadmapIndex) == reportedId) return;
            int dir = v.getDirection() ? -1 : 1;
            int[] tryOffsets = { dir, 2 * dir, -dir, -2 * dir };
            for (int off : tryOffsets) {
                int cand = wrap(roadmapIndex + off);
                if (map.get(cand) == reportedId) {
                    System.out.println(YELLOW + "Resynced slot " + roadmapIndex + " -> " + cand + RESET);
                    roadmapIndex = cand;
                    return;
                }
            }
            System.out.println(RED + "Lost position (slot " + roadmapIndex + " says " + map.get(roadmapIndex)
                    + ", car says " + reportedId + "). Waiting for the finish line." + RESET);
            lapSynced = false;
        }

        /**
         * How many pieces until a car at slot `idx`, driving in direction `rev`, is on an intersection?
         * 0 = it's on one, 1 = the next piece is one, ... -1 = there is none.
         */
        private int distToIntersection(int idx, boolean rev) {
            List<Integer> map = v.getRoadmap();
            for (int d = 0; d < lapLength; d++) {
                if (map.get(wrap(idx + (rev ? -d : d))) == INTERSECTION_ID) return d;
            }
            return -1;
        }

        /** Does another car (at slot `idx` going `rev`) have a claim on the intersection, and on which crossing? */
        private int claimedSlot(int idx, boolean rev, int dist) {
            return wrap(idx + (rev ? -dist : dist));
        }

        /** Must I let another car through the intersection first? Same answer on every car, see header. */
        private boolean mustYield() {
            boolean myRev = v.getDirection();
            int myDist = distToIntersection(roadmapIndex, myRev);
            if (myDist < 0) return false;
            int mySlot = claimedSlot(roadmapIndex, myRev, myDist);   // which crossing of the intersection I'm heading for
            try {
                for (java.util.Map.Entry<String, VehicleData> e : v.vehicleDatabase.entrySet()) {
                    VehicleData o = e.getValue();
                    int theirDist;
                    int theirSlot = -1;
                    if (o.getRoadmapIndex() >= 0 && o.getLap() == lapLength) {
                        theirDist = distToIntersection(o.getRoadmapIndex(), o.getDirection());
                        if (theirDist >= 0) theirSlot = claimedSlot(o.getRoadmapIndex(), o.getDirection(), theirDist);
                    } else {
                        // That car doesn't know its slot yet: all we can tell is whether it is ON an intersection
                        theirDist = (o.getCarRoadpiece() == INTERSECTION_ID) ? 0 : -1;
                    }
                    if (theirDist < 0 || theirDist > CLAIM_RANGE) continue;           // not claiming it
                    if (theirSlot == mySlot && o.getDirection() == myRev) continue;   // same line as me, not crossing
                    if (theirDist < myDist) return true;                              // they're closer, they go first
                    if (theirDist == myDist && e.getKey().compareTo(v.getUDPID()) < 0) return true; // tie: smaller id first
                }
            } catch (java.util.ConcurrentModificationException e) {
                return true; // the UDP thread is mid-update; play it safe, we re-check on the next tick
            }
            return false;
        }

        /** Called on every position update. On the piece right before an intersection, yields if someone has priority. */
        private synchronized void checkIntersection() {
            if (holding || !lapSynced) return;                                   // already waiting / index not trustworthy yet
            if (distToIntersection(roadmapIndex, v.getDirection()) != 1) return; // only decide on the piece right before it
            if (!mustYield()) return;                                            // nobody has priority, drive on

            holding = true;
            holdStartedAt = System.currentTimeMillis();
            System.out.println(YELLOW + "Another car has priority at the intersection, waiting before it." + RESET);
            v.sendMessage(new SetSpeedMessage(0, 2500));       // explicit deceleration (accel 0 may not brake)
        }

        /** Called from run()'s loop. Resumes the car as soon as nobody has priority over it any more. */
        public synchronized void releaseIfClear() {
            if (!holding) return;
            boolean timedOut = System.currentTimeMillis() - holdStartedAt > HOLD_TIMEOUT_MS;
            if (!lapSynced || timedOut || !mustYield()) {
                holding = false;
                System.out.println(GREEN + "Intersection clear, resuming." + RESET);
                v.sendMessage(new SetSpeedMessage(cruiseSpeed, cruiseSpeed));
            }
        }

        // ------------------------------------------------------------------
        // Remembering other cars, but only for a limited time
        // A car that went offline never says goodbye, so its last position would otherwise stay in
        // vehicleDatabase forever. Every entry carries the time we last heard from that car, and
        // anything older than STALE_MS is deleted. Because a stopped car stops sending position updates,
        // every car also re-announces itself every HEARTBEAT_MS, so a car that is merely waiting is not forgotten.
        // ------------------------------------------------------------------
        private final long STALE_MS = 2000;
        private final long HEARTBEAT_MS = 500;
        private volatile LocalizationPositionUpdateMessage lastLpud = null;
        private long lastBroadcastAt = 0;

        /** Deletes every car we haven't heard from for STALE_MS. Called from run()'s loop and on each position update. */
        public synchronized void purgeStale() {
            v.vehicleDatabase.entrySet().removeIf(e -> {
                boolean stale = e.getValue().isStale(STALE_MS);
                if (stale) {
                    System.out.println(YELLOW + "Forgetting car " + e.getKey() + " (nothing heard for " + STALE_MS + " ms)" + RESET);
                }
                return stale;
            });
        }

        /** Tells the other cars where I am. The speed is sent as 0 while I'm waiting at an intersection. */
        private void broadcast(LocalizationPositionUpdateMessage lpud) {
            lastLpud = lpud;
            lastBroadcastAt = System.currentTimeMillis();
            try {
                udpnode.sendCarInfo(lpud, "\ndriving direction=" + String.valueOf(v.getDirection())
                        + "\nidx=" + (lapSynced ? roadmapIndex : -1) + "\nlap=" + lapLength
                        + "\nspd=" + (holding ? 0 : lpud.getSpeed()));
            } catch (Exception e) {
                System.out.println("UDP Send Error");
                e.printStackTrace(); // or log it / handle it properly
            }
        }

        /** Called from run()'s loop: re-announce myself if I haven't spoken for HEARTBEAT_MS (e.g. I'm stopped). */
        public void heartbeat() {
            LocalizationPositionUpdateMessage last = lastLpud;
            if (last != null && System.currentTimeMillis() - lastBroadcastAt >= HEARTBEAT_MS) {
                broadcast(last);
            }
        }

        // ------------------------------------------------------------------
        // Lanes
        // Lane offsets come straight from ChangeLaneMessage (-68, -23, +23, +68), always in the frame of the car that
        // is driving: a car going the other way sees the lanes mirrored, so other cars' offsets are flipped into MY frame.
        // ------------------------------------------------------------------
        private final float SAME_LANE_GAP = 50;   // closer than this sideways = in each other's lane (deliberately wide)
        private final float LANE_TOL = 10;        // "someone is sitting in that lane" for the random lane picker
        private final int FRONT_LOOKAHEAD = 2;    // pieces ahead the front end swerve looks at
        private final long SWERVE_COOLDOWN_MS = 800; // a lane change takes a moment; don't send another while it's under way
        private final Random rand = new Random();
        private long lastSwerveAt = 0;

        /** Another car's sideways position, expressed in MY frame. */
        private float offsetInMyFrame(VehicleData o) {
            return (v.getDirection() != o.getDirection()) ? -o.getCarOffset() : o.getCarOffset();
        }

        /** Is nobody in (or right next to) that lane on my piece, the next one or the one just behind me? */
        private boolean laneIsFree(float targetOffset) {
            for (VehicleData o : v.vehicleDatabase.values()) {
                int ahead = piecesAhead(o);
                if (ahead < 0)
                    continue;
                boolean nearby = ahead <= 1 || ahead == lapLength - 1;
                if (nearby && Math.abs(targetOffset - offsetInMyFrame(o)) < LANE_TOL)
                    return false;
            }
            return true;
        }

        /** The random lane change at the finish line. */
        private void pickRandomLane() {
            ChangeLaneMessage target;
            String name;
            switch (rand.nextInt(3)) {
                case 0:
                    target = clm.moveSecondLane();
                    name = "second";
                    break;
                case 1:
                    target = clm.moveThirdLane();
                    name = "third";
                    break;
                default: // the outside lane that matches my direction of travel
                    target = v.getDirection() ? clm.moveFourthLane() : clm.moveFirstLane();
                    name = "outside";
                    break;
            }
            if (laneIsFree(target.getOffsetFromCenter())) {
                System.out.println(CYAN + "MOVING TO THE " + name.toUpperCase() + " LANE" + RESET);
                lastSwerveAt = System.currentTimeMillis();
                v.sendMessage(target);
            } else {
                System.out.println(CYAN + "We wanted the " + name + " lane, but someone is there" + RESET);
            }
        }

        /**
         * Head-on: exactly one car moves. The faster car does (as before); on equal speed the smaller UDP id does
         * (before, equal speeds meant nobody moved). Both cars reach the same answer from the same data.
         * Two cars that both dodged would choose the same physical lane when only one lane is safe.
         */
        private boolean iMustSwerve(int mySpeed, String otherId, VehicleData o) {
            if (mySpeed != o.getCarSpeed())
                return mySpeed > o.getCarSpeed();
            return v.getUDPID().compareTo(otherId) < 0;
        }

        /**
         * Moves to the lane that is safest given where everybody within FRONT_LOOKAHEAD pieces ahead of me is.
         * A lane is "safe" if it is at least SAME_LANE_GAP away from all of them (the same distance the collision
         * check uses), so after the move the other car no longer counts as being in my lane.
         * Among safe lanes it takes the smallest sideways move; if no lane is safe, the one furthest from everybody.
         */
        private synchronized void swerveToSafeLane(float myOffset) {
            long now = System.currentTimeMillis();
            if (now - lastSwerveAt < SWERVE_COOLDOWN_MS)
                return; // still carrying out the last lane change

            List<Float> threats = new ArrayList<>();
            for (VehicleData o : v.vehicleDatabase.values()) {
                int ahead = piecesAhead(o);
                if (ahead >= 0 && ahead <= FRONT_LOOKAHEAD)
                    threats.add(offsetInMyFrame(o));
            }

            ChangeLaneMessage[] lanes = { clm.moveFirstLane(), clm.moveSecondLane(), clm.moveThirdLane(),
                    clm.moveFourthLane() };
            ChangeLaneMessage best = null;
            boolean bestSafe = false;
            float bestGap = -1;
            float bestMove = Float.MAX_VALUE;
            for (ChangeLaneMessage lane : lanes) {
                float target = lane.getOffsetFromCenter();
                float gap = Float.MAX_VALUE;
                for (float t : threats)
                    gap = Math.min(gap, Math.abs(target - t));
                float move = Math.abs(target - myOffset);
                boolean safe = gap >= SAME_LANE_GAP;

                boolean better;
                if (best == null)
                    better = true;
                else if (safe != bestSafe)
                    better = safe;           // a safe lane always beats an unsafe one
                else if (safe)
                    better = move < bestMove; // among safe lanes: smallest sideways move
                else
                    better = gap > bestGap;   // nothing is safe: furthest from everyone
                if (better) {
                    best = lane;
                    bestSafe = safe;
                    bestGap = gap;
                    bestMove = move;
                }
            }

            lastSwerveAt = now;
            System.out.println(CYAN + "Swerving from offset " + myOffset + " to lane at " + best.getOffsetFromCenter()
                    + (bestSafe ? " (safe)" : " (no fully safe lane, picked the furthest)") + RESET);
            v.sendMessage(best);
        }

        // Current State: 11/1/2026\
        // Will attempt to avoid collision
        @Override
        public void messageReceived(LocalizationPositionUpdateMessage lpud) {

            System.out.println(RED + lpud.toString() + RESET);
            purgeStale();

            // Determine our direction from the finish line (the one unique piece). Set it BOTH ways;
            // previously it could only ever become true.
            if (lpud.getRoadPieceId() == 34) {
                v.setCarDirection(lpud.isParsedReverse()); // true means going backwards
                if (lpud.isParsedReverse()) {
                    System.out.println(PURPLE + "Car is going in Reverse" + RESET);
                }
            }

            // Where am I? Three steps, see the helper methods below:
            //  1. the finish line (34) is unique, so seeing it pins roadmapIndex exactly
            //  2. every transition message then moves roadmapIndex one slot (onTransition)
            //  3. the piece ID the car reports is only used to DOUBLE CHECK that slot (verifyIndex)
            currentPiece = lpud.getRoadPieceId();
            if (lapLength > 0 && currentPiece == finishLineId) {
                roadmapIndex = lapLength - 1;       // 34 is the last entry of the saved roadmap
                lapSynced = true;
            } else if (lapSynced) {
                verifyIndex(currentPiece);
            }
            if (currentPiece != prevPiece) {
                System.out.println("Now on piece " + currentPiece + ", slot " + (lapSynced ? roadmapIndex : -1));
                prevPiece = currentPiece;
            }

            // // THIS IS MY BLOCK SIMULATOR!!!!
            // if (lpud.getRoadPieceId() == block.getCarRoadpiece()) {// If we're on thesame
            // roadpiece
            // System.out.println("Same roadpiece");
            // if (Math.abs(lpud.getOffsetFromRoadCenter() - block.getCarOffset()) < 8) {//
            // // If we're in the threshhold of colliding
            // System.out.println(PURPLE + "THRESHOLD: " + lpud.getOffsetFromRoadCenter() +
            // "-" + block.getCarOffset() + "= " + (lpud.getOffsetFromRoadCenter() -
            // block.getCarOffset()));
            // if (lpud.getSpeed() > block.getCarSpeed()) {// Id I'm going faster than you
            // System.out.println(YELLOW + "WE'RE GOING TO
            // BLOOOOOOOOOOOCCCCCCCCCCCKKKKKKKKKKKK" + RESET);
            // rearEndCollision.rearEndProtocol(v, lpud.getOffsetFromRoadCenter());
            // }
            // }
            // } else {
            // System.out.println("Nah, I'd dodge");
            // }

            // v.vehicleDatabase.forEach((id, vD) -> {
            // System.out.println(YELLOW + "ID: [" + id + "] Location ID: " +
            // vD.getCarLocation());
            // System.out.println(YELLOW + "ID: [" + id + "] Roadpiece ID: " +
            // vD.getCarRoadpiece());
            // System.out.println(YELLOW + "ID: [" + id + "] Current Speed: " +
            // vD.getCarSpeed());
            // System.out.println(YELLOW + "ID: [" + id + "] Offset: " + vD.getCarOffset());
            // });

            // System.out.println(GREEN + "Current Piece ID LTUD: " +
            // ltud.getRoadPieceId();

            /*
             * Random Lane Picker
             *
             */
            if (lpud.getRoadPieceId() == finishLineId && finishLineSwitch == true) {
                maxRoadsize = roadmapIndex + 1;
                System.out.println("Roadmap size: " + v.getRoadmap().size());
                for (int i = 0; i < maxRoadsize; i++) {
                    System.out.println("Roadpiece" + i + ": " + v.getRoadmap().get(i));
                }
                System.out.println(CYAN + "At the Finish Line!\n" + "RoadmapIndex: " + roadmapIndex + RESET);

                // Roll the lane ONCE (not once per other car, and even when we are alone)
                pickRandomLane();
                finishLineSwitch = false;

                /*
                 * For some Reason the roadmap scanner has a bug where even though I stop
                 * scanning it keeps going and I can't do anything about it yet
                 * but the first n tracks it writes down is the true map, so we can take the max
                 * value of the pieces scan that gets reset
                 * everytime it hits the finish line
                 */
            }

            if (lpud.getRoadPieceId() != finishLineId) {
                finishLineSwitch = true;
            }

            broadcast(lpud);

            checkIntersection();

            v.vehicleDatabase.forEach((id, vD) -> {

                // How many track pieces is this car ahead of me, along MY direction of travel?
                // (-1 = can't tell yet). Compares slots, so duplicate piece IDs can't fool it.
                int ahead = piecesAhead(vD);
                if (ahead == 2) {
                    System.out.println(GREEN + "A Car is 2 pieces away" + RESET);
                } else if (ahead == 1) {
                    System.out.println(GREEN + "There is a car right ahead of us" + RESET);
                }
                if (ahead < 0)
                    return; // can't tell where it is, so don't react

                // Same (physical) lane? Offsets are mirrored for a car going the other way.
                boolean sameLane = Math.abs(lpud.getOffsetFromRoadCenter() - offsetInMyFrame(vD)) < SAME_LANE_GAP;
                if (!sameLane)
                    return;

                if (v.getDirection() != vD.getDirection()) {
                    System.out.println(PURPLE + "WE ARE GOING DIF DIRECTIONS" + RESET);
                    /*
                     * FRONT END: look FRONT_LOOKAHEAD pieces ahead (closing speed is the sum of both cars).
                     * Exactly one car swerves, chosen the same way on both cars, so they never both dodge
                     * into the same lane. It swerves to a lane that is safe, not just "some other lane".
                     */
                    if (ahead <= FRONT_LOOKAHEAD && iMustSwerve(lpud.getSpeed(), id, vD)) {
                        System.out.println(GREEN + "FRONT END: swerving, car " + id + " is " + ahead + " piece(s) ahead" + RESET);
                        swerveToSafeLane(lpud.getOffsetFromRoadCenter());
                    }
                } else if (ahead <= LOOKAHEAD && lpud.getSpeed() > vD.getCarSpeed()) {
                    /*
                     * REAR END COLLISION PROTOCOL (unchanged)
                     */
                    System.out.println(GREEN + "REEEEAR END COLLISION PROTOCAL" + RESET);
                    rearEndCollision.rearEndProtocol(v, lpud.getOffsetFromRoadCenter());
                }
            });
        }
    }
}