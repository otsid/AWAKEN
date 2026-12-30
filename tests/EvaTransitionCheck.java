package local.roaddeck;
public class EvaTransitionCheck {
 public static void main(String[] args){
  EvaTransition t=new EvaTransition();
  assert t.frame(0,false,true,true)==0;
  assert t.frame(10000,true,true,true)==0;
  assert t.running();
  float prev=0;
  for(int i=1;i<=EvaTransition.PREVIEW_MS;i++){
   float v=t.frame(10000+i,true,true,true);
   assert v>=prev&&v<=1;
   int step=EvaTransition.pose(v)-EvaTransition.pose(prev);assert step>=0&&step<=1;prev=v;
  }
  assert !t.running()&&prev==1;
  assert EvaTransition.pose(prev)==71&&EvaTransition.pose(0)==0;
  assert t.frame(15100,false,true,true)==1;
  assert t.frame(15100+EvaTransition.RECOVER_MS,false,true,true)==0;
  assert t.frame(18000,true,true,false)==0;
  float mid=t.frame(18800,true,true,false);assert mid==.5f;
  assert t.frame(18800,false,true,false)==mid;
  assert t.frame(19600,false,true,false)==0;
  assert t.frame(20000,true,false,false)==1&&!t.running();
  assert t.frame(21200,false,true,false)==1&&t.running();
  assert t.frame(22800,false,true,false)==0;
  assert t.frame(28000,true,true,false)==1&&!t.running();
  t.reset();assert t.frame(18000,true,true,false)==1;
  assert EvaTransition.bow(0)==0&&EvaTransition.bow(1)==0;
  assert EvaTransition.strike(.51f)>.99f&&EvaTransition.strike(1)==0;
  assert EvaTransition.mix(0xff000000,0xffffffff,1)==0xffffffff;
  assert EvaTransition.mix(0xff000000,0xffffffff,0)==0xff000000;
  System.out.println("EVA transition: 5000 samples, reversal, reduced motion, timing and reset passed");
 }
}
