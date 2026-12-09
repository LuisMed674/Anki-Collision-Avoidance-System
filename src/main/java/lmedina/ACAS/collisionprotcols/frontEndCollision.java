package lmedina.ACAS.collisionprotcols;

import de.adesso.anki.Vehicle;
import de.adesso.anki.messages.ChangeLaneMessage;

public class frontEndCollision {
    
    private static ChangeLaneMessage clm = new ChangeLaneMessage(0, 500, 500);

    private  frontEndCollision(){
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    public static void frontEndProtocol(Vehicle v, float offset){
        /*
        *At this point the car has already decided that it is going to collide by front end so
        *it needs to swerve out the way.

        We have also decided at this point that this car must be the one to move because it is faster
        */
        System.out.println("Rerouting car...");
        System.out.println("My Offset: " + offset);
        //We need to find out what lane it is in.
        if(-72.0f <= offset && offset < -34.0f ){//It's in the first lane
            v.sendMessage(clm.moveThirdLane());
            System.out.println("Move Third lane from first");
        }else if(34.0f < offset && offset <= 72.0 ){ //It's in the fourth lane~ 
            v.sendMessage(clm.moveSecondLane());
            System.out.println("Move second lane from fourth");

        }else if(0.0f < offset && offset <= 34.0f){ //It's in the third lane~ we need to decide if we're going to swerve left or right
        //Solution: Just go to second lane because there will be more space if we end upmoving to far and ending up in the third lane
        //First Lane is now reserved for map scanning reasons
            v.sendMessage(clm.moveSecondLane());
            System.out.println("Move Second lane from third");
        }else if(-34.0f < offset && 0.0f<=offset){//We are in the second lane or dead center. Need to move to Fourth lane
            v.sendMessage(clm.moveFourthLane());
            System.out.println("Move Fourth lane from second or center ");

        }

    }


    }


