package ru.cardboard.hands;
final class PalmAimTest{
    private static void require(boolean good,String reason){if(!good)throw new AssertionError(reason);}
    public static void main(String[] args){
        float[] hand=new float[63];
        for(int i=0;i<21;i++){hand[i*3]=.03f;hand[i*3+1]=-.01f;hand[i*3+2]=-.40f;}
        float[] eye=new float[16], before=new float[2], after=new float[2],contact=new float[3];
        eye[0]=eye[5]=eye[10]=eye[15]=1f;
        require(VRSpatial.projectPointer(before,eye,eye,-.27f,HandMesh.palm(hand,0),HandMesh.palm(hand,1),HandMesh.palm(hand,2)),"open hand ray");
        PinchContact.midpoint(contact,hand);float touch=contact[0];
        hand[12]+=.04f;hand[24]+=.06f;
        PinchContact.midpoint(contact,hand);
        require(contact[0]>touch,"tip motion still moves contact");
        require(VRSpatial.projectPointer(after,eye,eye,-.27f,HandMesh.palm(hand,0),HandMesh.palm(hand,1),HandMesh.palm(hand,2)),"pinch ray");
        require(before[0]==after[0]&&before[1]==after[1],"pinch does not steer the palm pointer");
        for(int i=0;i<21;i++)hand[i*3]+=.02f;
        VRSpatial.projectPointer(after,eye,eye,-.27f,HandMesh.palm(hand,0),HandMesh.palm(hand,1),HandMesh.palm(hand,2));
        require(after[0]>before[0],"moving entire palm moves pointer");
        System.out.println("PASS 5 palm pointer and pinch separation assertions");
    }
}
