package local.roaddeck;

final class Connectors {
    private final Main a;
    private DriveDialog template;
    Connectors(Main host){a=host;}
    void list(String title,String[] names,java.util.function.IntConsumer action){
        if(!a.visible||a.isFinishing()||names.length==0)return;
        close();
        DriveDialog dialog=new DriveDialog.Builder(a).setTitle(title)
            .setItems(names,(d,i)->action.accept(i)).setNegativeButton("取消",null).create();
        template=dialog;
        dialog.setOnDismissListener(d->{if(template==dialog)template=null;});
        dialog.show();
    }
    void close(){if(template!=null&&template.isShowing())template.dismiss();}
}
