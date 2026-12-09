package lmedina.ACAS;

public class VehicleData{
    private int carLocation;
    private int carRoadpiece;
    private float carOffset;
    private int carSpeed;
    private boolean direction;
    private int roadmapIndex;   // which SLOT of the scanned lap the car is on (-1 = unknown). A piece ID can repeat, a slot can't.
    private long updatedAt;      // when we last heard from this car (System.currentTimeMillis())
    private int lap;            // length of that car's lap, so we only compare slots between cars with the same map

    public VehicleData(){
        this.carLocation = 0;
        this.carRoadpiece = 0;
        this.carOffset = 0;
        this.carSpeed = 0;
        this.direction = false;
        this.roadmapIndex = -1;
        this.lap = 0;
        this.updatedAt = 0;
    }

    /** Call whenever a packet from this car arrives. */
    public void touch(){
        this.updatedAt = System.currentTimeMillis();
    }

    /** True if we have not heard from this car for more than maxAgeMs, i.e. it is probably gone. */
    public boolean isStale(long maxAgeMs){
        return System.currentTimeMillis() - this.updatedAt > maxAgeMs;
    }

    public void setRoadmapIndex(int idx){
        this.roadmapIndex = idx;
    }

    public void setLap(int lap){
        this.lap = lap;
    }

    public void setCarLocation(int sCL){
        this.carLocation = sCL;
    }

    public void setCarRoadpiece(int sCR){
        this.carRoadpiece = sCR;
    }

    public void setCarOffset(float cOS){
        this.carOffset = cOS;
    }

    public void setCarSpeed(int cS){
        this.carSpeed = cS;
    }

    public void setCarDirection(boolean direction){
        this.direction = direction;
    }

    public int getCarLocation(){
        return this.carLocation;
    }

    public int getCarRoadpiece(){
        return this.carRoadpiece;
    }

    public float getCarOffset(){
        return this.carOffset;
    }

    public int getCarSpeed(){
        return this.carSpeed;
    }

    public boolean getDirection(){
        return this.direction;
    }

    public int getRoadmapIndex(){
        return this.roadmapIndex;
    }

    public int getLap(){
        return this.lap;
    }
}