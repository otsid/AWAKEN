#define TELEMETRY_TEST
#include "../app/src/main/cpp/telemetry.c"
#include "esp_fardriver_protocol.h"
#include <assert.h>
#include <stdio.h>
#ifdef NDEBUG
#error EspProtocolCheck requires assertions
#endif

// Synthetic F400-shaped responses with fixed A8 checksum bytes. No device data.
static void check_f400(void) {
    const int id = ESP_BMS_CTRL_TYPE_APT_A8;
    uint8_t out[ESP_BMS_CTRL_FRAME_MAX_LEN];
    int v[COUNT];
    uint8_t init[50] = {0xa8,1,2,0x22,10,42,[48]=0x95,0x8a};
    uint8_t live[39] = {0xa8,1,2,0x24,1,31,31,3,38,0,241,255,76,80,0,0,85,0,2,0x12,[37]=0x2d,0x5a};
    const uint8_t poll[] = {0xa8,2,1,0x24,1,0x1b,0x8c,0x95};
    for (size_t split = 1; split < sizeof(live); ++split) {
        reset(id, NULL, 0);
        assert(request(id, 2, false, 0, out) == 8 && out[5] == 0x1f);
        init[49] ^= 1;
        assert(!decode(id, init, sizeof(init), v));
        assert(request(id, 2, false, 0, out) == 8 && out[5] == 0x1f);
        init[49] ^= 1;
        assert(!decode(id, init, split, v));
        assert(!decode(id, init+split, sizeof(init)-split, v));
        assert(request(id, 2, false, 0, out) == sizeof(poll) && !memcmp(out,poll,sizeof(poll)));
        assert(!decode(id, live, split, v));
        assert(decode(id, live+split, sizeof(live)-split, v));
        assert(v[MV]==79900 && v[CENTI_A]==380 && v[RPM]==15);
        assert(v[TEMP]==21 && v[MOTOR]==25 && v[GEAR]==2 && v[SPEED]==INT_MIN);
        assert(!decode(id, init, sizeof(init), v));
        assert(request(id, 4, true, 0, out) == sizeof(poll) && !memcmp(out,poll,sizeof(poll)));
        live[38] ^= 1;
        assert(!decode(id, live, sizeof(live), v));
        live[38] ^= 1;
    }
    uint8_t joined[89];
    memcpy(joined, live, sizeof(live));
    memcpy(joined+sizeof(live), init, sizeof(init));
    assert(decode(id, joined, sizeof(joined), v) && v[MV]==79900);
    // Preserve the synthetic payload sum while changing the direction and level.
    for (int model=8;model<=17;model+=9) {
        reset(model,NULL,0);
        assert(!decode(model,init,sizeof(init),v));
        live[16]=83;live[19]=0x14;
        assert(decode(model,live,sizeof(live),v) && v[GEAR]==256);
        live[16]=103;live[19]=0;
        assert(decode(model,live,sizeof(live),v) && v[GEAR]==INT_MIN);
        live[16]=36;live[18]='3';live[19]=0x12;
        assert(decode(model,live,sizeof(live),v) && v[GEAR]==3);
        live[16]=85;live[18]=2;
    }
    uint8_t legacy[32]={0xdf,[30]=5,0xda};
    for(int model=9; model<=18; model++){
        if(model!=9&&model!=17&&model!=18)continue;
        reset(model,NULL,0);
        assert(decode(model,legacy,sizeof(legacy),v) && v[GEAR]==INT_MIN);
    }
    reset(id, NULL, 0);
    puts("APT A8: F400 init, poll, fragmented and joined frames, bad checksums and reset passed");
}

static void sum8(uint8_t *p, size_t n) {
    p[n-1] = 0;
    for (size_t i=0; i<n-1; i++) p[n-1] += p[i];
}

static void check_gears(void) {
    int v[COUNT];
    uint8_t foc[16]={0xaa,0,0,0,8,[15]=0xb2};
    reset(3,NULL,0);
    assert(decode(3,foc,sizeof(foc),v) && v[GEAR]==1);
    uint8_t cal[16]={0xaa,0x55,13,0x60,[8]=10,[10]=10};
    uint8_t live[29]={0xaa,0x55,26,0x62,[27]=0x32};
    sum8(cal,sizeof(cal));sum8(live,sizeof(live));
    reset(4,NULL,0);
    assert(!decode(4,live,sizeof(live),v));
    assert(!decode(4,cal,sizeof(cal),v));
    assert(decode(4,live,sizeof(live),v) && v[GEAR]==2);
    live[2]=20;sum8(live,23);
    assert(decode(4,live,23,v) && v[GEAR]==INT_MIN);
    uint8_t status[14]={0x0a,0x55,0x10,0,0,12,0,0,4};
    uint8_t rpm[20]={0x0a,0x55,0x10,0,0,1,20};
    reset(16,NULL,0);
    assert(decode(16,status,sizeof(status),v) && v[GEAR]==4);
    assert(decode(16,rpm,sizeof(rpm),v) && v[GEAR]==INT_MIN);
    puts("YuanQu, Lingbo calibration and short pages, Hobbywing status and RPM separation passed");
}

static void check_bluelive(void) {
    int v[COUNT];
    uint8_t blue[56] = {0x55,0xe0,2,[13]=0xfa,0x43,[17]=0x70,0x42,[21]=0x20,0xc0};
    sum8(blue,sizeof(blue));
    reset(2,NULL,0);
    assert(!decode(2,blue,15,v));
    assert(decode(2,blue+15,41,v) && v[MV]==60000 && v[CENTI_A]==-250 && v[RPM]==500 && v[GEAR]==INT_MIN);
    blue[55] ^= 1;
    assert(!decode(2,blue,sizeof(blue),v));
}

static void check_datai(void) {
    int v[COUNT];
    uint8_t combined[42] = {1,5,2,0,0,28,12,0,0x58,2,[35]=1,5,2,1,0,0,9};
    sum8(combined,35);
    reset(5,NULL,0);
    assert(decode(5,combined,sizeof(combined),v) && v[MV]==60000 && v[SPEED]==120 && v[GEAR]==INT_MIN);
    assert(!decode(5,combined+35,7,v));
    combined[38]=0;
    sum8(combined+35,7);
    assert(!decode(5,combined+35,7,v));
}

static void check_zhike(void) {
    uint8_t buf[71]={0xaa,0x13,0,[65]=0xff,0xff,0xaa,0x13,0,1};
    int v[COUNT];
    reset(11,NULL,0);
    assert(decode(11,buf,sizeof(buf),v) && v[CENTI_A]==0);
    assert(!decode(11,buf+67,4,v));
    assert(decode(11,buf,67,v) && v[CENTI_A]==0);
    reset(11,NULL,0);
    buf[45]=0x10;buf[46]=1;buf[65]=0xef;buf[66]=0xfe;
    assert(decode(11,buf,67,v) && v[GEAR]==3);
    buf[46]=0;buf[66]=0xff;
    assert(decode(11,buf,67,v) && v[GEAR]==INT_MIN);
}

static void check_jiazhou(void) {
    int v[COUNT];
    uint8_t page[]={0x60,0xa4,0,9,0x98,60,15,10,40,0,41,0,2};
    reset(14,NULL,0);
    assert(decode(14,page,sizeof(page),v) && v[POWER]==900 && v[MOTOR]==40 && v[GEAR]==2);
    page[6]=page[8]=0xc0;
    assert(decode(14,page,sizeof(page),v) && v[MV]==60000 && v[CENTI_A]==INT_MIN &&
           v[POWER]==INT_MIN && v[MOTOR]==INT_MIN);
    uint8_t invalid[]={0x60,0xa4,0,17,0x98,60,0xce,0x7f,0xff,0xff,0xff,10,0xce,0,0xff,0xff,0xff,0,41,0,2};
    assert(decode(14,invalid,sizeof(invalid),v) && v[CENTI_A]==INT_MIN && v[MOTOR]==INT_MIN);
}

static void crc_tail(uint8_t *frame, size_t n) {
    unsigned crc=0xffff;
    for (size_t i=1;i<n-2;i++) {
        crc ^= frame[i];
        for (int bit=0;bit<8;bit++) crc=(crc>>1)^((crc&1)?0xa001:0);
    }
    frame[n-2]=crc;
    frame[n-1]=crc>>8;
}

static void check_yanxin(void) {
    int v[COUNT];
    uint8_t out[ESP_BMS_CTRL_FRAME_MAX_LEN];
    uint8_t ack[14]={0xaa,12,0,0,1,0x1f};
    uint8_t live[46]={0xaa,44,0,0,1,1,[12]=0x58,2,[16]=0x78,0x50};
    uint8_t params[12]={0xaa,10,0,0,1,5,0xdc,5,0x90,1};
    crc_tail(params,sizeof(params));
    crc_tail(ack,sizeof(ack));
    crc_tail(live,sizeof(live));
    reset(7,(const uint8_t *)"test",4);
    assert(request(7,0,false,0,out));
    assert(!decode(7,live,sizeof(live),v));
    assert(!decode(7,ack,sizeof(ack),v));
    assert(request(7,1,false,0,out));
    assert(decode(7,live,sizeof(live),v) && v[MV]==60000 && v[RPM]==600 && v[SPEED]==INT_MIN);
    assert(!decode(7,params,sizeof(params),v));
    assert(decode(7,live,sizeof(live),v) && v[RPM]==600 && v[SPEED]==540);
    assert(!decode(7,ack,sizeof(ack),v));
    reset(7,NULL,0);
    assert(!decode(7,ack,sizeof(ack),v) && !request(7,1,false,0,out));
}

static void check_fardriver_speed(void) {
    // CRC telemetry E2 and calibration D0 (120/70-12, 1:1).
    int v[COUNT];
    uint8_t live[16]={0xaa,0x80,[8]=0x58,2};
    uint8_t params[16]={0xaa,0xaf,[6]=70,12,120,0,60,0};
    uint16_t crc=esp_fardriver_crc(live,14);
    live[14]=crc>>8;live[15]=crc;
    crc=esp_fardriver_crc(params,14);
    params[14]=crc>>8;params[15]=crc;
    reset(1,NULL,0);
    assert(decode(1,live,16,v) && v[RPM]==600 && v[SPEED]==INT_MIN);
    assert(!decode(1,params,16,v));
    assert(decode(1,live,16,v) && v[RPM]==600 && v[SPEED]==534);
    reset(1,NULL,0);
    assert(decode(1,live,16,v) && v[SPEED]==INT_MIN);
}

static void check_auto(void) {
    int v[COUNT];
    uint8_t init[50]={0xa8,1,2,0x22,10,42,[48]=0x95,0x8a};
    uint8_t out[ESP_BMS_CTRL_FRAME_MAX_LEN];
    reset(17,NULL,0);
    assert(!decode(17,init,sizeof(init),v));
    for (int step=1;step<10;step++)
        assert(request(17,step,false,0,out)==8 && out[0]==0xa8 && out[5]==0x1b);
}

static void check_joined(void) {
    int v[COUNT];
    uint8_t pages[60]={0x55,20,0x84,16,0,10,0,1,0,[19]=0xaa,
                      0x55,20,0x83,0,77,0x17,0x70,[39]=0xaa,
                      0x55,20,0x83,0,78,0x17,0x70,[59]=0xaa};
    reset(108,NULL,0);
    assert(decode(108,pages,40,v) && v[SOC]==77);
    reset(108,NULL,0);
    assert(decode(108,pages,55,v) && v[SOC]==77);
    assert(decode(108,pages+55,5,v) && v[SOC]==78);
    assert(decode(108,pages,sizeof(pages),v) && v[SOC]==78);
    assert(!decode(108,pages,20,v));
}

// A BLE notification can finish one frame and contain many subsequent pages.
// The live page at the beginning must survive even when later pages carry no RPM.
static void check_long_notifications(void) {
    int v[COUNT];
    uint8_t burst[512]={0xaa,1,2,0x58,0,4,[14]=1,9};
    const uint8_t rpm[16]={0xaa,0,0,0,0,0,0,25,[15]=0xc3};
    for(size_t i=16;i<sizeof(burst);i+=16)memcpy(burst+i,rpm,16);
    reset(1,NULL,0);
    assert(!decode(1,burst,7,v));
    assert(decode(1,burst+7,233,v) && v[MV]==60000 && v[RPM]==25);
    assert(decode(1,burst,512,v) && v[MV]==60000 && v[RPM]==25);
    assert(decode(1,rpm,16,v) && v[MV]==INT_MIN && v[RPM]==25);
    uint8_t a8[39]={0xa8,1,2,0x24,1,31,31,3,38,0,241,255,76,80,0,0,85,0,2,0x12,[37]=0x2d,0x5a};
    uint8_t params[50]={0xa8,1,2,0x22,10,42,[48]=0x95,0x8a};
    memcpy(burst,a8,sizeof(a8));
    for(size_t i=39;i+50<=sizeof(burst);i+=50)memcpy(burst+i,params,sizeof(params));
    for(int id=8;id<=17;id+=9){
        reset(id,NULL,0);
        assert(!decode(id,burst,1,v));
        assert(decode(id,burst+1,238,v) && v[MV]==79900 && v[RPM]==15);
        assert(!decode(id,params,sizeof(params),v));
    }
    puts("FarDriver, A8 and automatic APT: long combined notifications passed");
}

static void check_suniu(void) {
    const int id = ESP_BMS_CTRL_TYPE_SUNIU;
    uint8_t out[ESP_BMS_CTRL_FRAME_MAX_LEN], frame[20]={0x28,16,0x93,0xf3,2,0xd0,0,30,
        0,0,1,44,1,94,2,88,0,0,0,0x29};
    for (size_t i=1; i<18; ++i) frame[18]^=frame[i];
    int v[COUNT];
    reset(id,NULL,0);
    for (unsigned step=0;step<6;++step) {
        size_t n=request(id,step,false,0,out);
        if (step%3==2) assert(n==6 && out[2]==0xd3 && out[3]==0xf3);
        else assert(n==5 && out[2]==(step%3 ? 0xe0 : 0xd0));
    }
    const uint8_t ack[]={0x28,1,0x55,0x54,0x29};
    const uint8_t gear[]={0x28,6,0x93,0xf1,0,3,0,0,0x67,0x29};
    assert(!decode(id,ack,sizeof(ack),v));
    for (size_t i=1; i<sizeof(frame); ++i) {
        reset(id,NULL,0);
        assert(!decode(id,frame,i,v));
        assert(decode(id,frame+i,sizeof(frame)-i,v));
        assert(v[RPM]==600 && v[MV]==72000 && v[CENTI_A]==300 && v[SPEED]==INT_MIN);
        assert(decode(id,gear,sizeof(gear),v) && v[GEAR]==3 && v[RPM]==INT_MIN);
        assert(!decode(id,ack,sizeof(ack),v));
    }
    frame[18]^=1;
    assert(!decode(id,frame,sizeof(frame),v));
    frame[18]^=1;
    uint8_t burst[512];
    memcpy(burst,frame,20);
    for (size_t i=20; i<510; i+=10) memcpy(burst+i,gear,10);
    memcpy(burst+510,frame,2);
    reset(id,NULL,0);
    assert(decode(id,burst,500,v) && v[RPM]==600 && v[GEAR]==3);
    assert(!decode(id,frame,1,v));
    assert(decode(id,burst+1,511,v) && v[RPM]==600 && v[GEAR]==3);
    assert(decode(id,frame+2,18,v) && v[RPM]==600 && v[GEAR]==INT_MIN);
    // No speed without tire parameters. 1500 mm, both factors 1.0.
    uint8_t params[]={0x28,13,0x94,0,150,5,220,0,151,8,0,0,152,8,0,0,0x29};
    for (size_t i=1;i<15;i++) params[15]^=params[i];
    assert(!decode(id,params,sizeof(params),v));
    assert(decode(id,frame,sizeof(frame),v) && v[SPEED]==540);
    assert(decode(id,gear,sizeof(gear),v) && v[SPEED]==INT_MIN);
    frame[18]^=frame[14]^frame[15];frame[14]=frame[15]=0;
    assert(decode(id,frame,sizeof(frame),v) && v[RPM]==0 && v[SPEED]==0);
    reset(id,NULL,0);
    assert(decode(id,frame,sizeof(frame),v) && v[RPM]==0 && v[SPEED]==INT_MIN);
    puts("Suniu: startup, F3 fragments, checksum, long notifications and field expiry passed");
}

int main(void) {
    check_suniu();
    check_fardriver_speed();
    check_long_notifications();
    check_gears();
    check_bluelive();
    check_datai();
    check_zhike();
    check_jiazhou();
    check_yanxin();
    check_auto();
    check_joined();
    check_f400();
    uint8_t out[ESP_BMS_CTRL_FRAME_MAX_LEN] = {0};
    int v[COUNT];
    const uint8_t digits[] = {1, 2, 3, 4, 5, 6};
    assert(esp_bms_ctrl_protocol_count() == 18);
    for (int id = 1; id <= 18; id++) {
        reset(id, NULL, 0);
        assert(esp_bms_ctrl_protocol_get(id));
        if (id == 7) {
            assert(!request(id, 0, false, 0, out));
            reset(id, (const uint8_t *)"test", 4);
            assert(request(id, 0, false, 0, out));
            assert(!request(id, 1, false, 0, out));
            assert(!request(id, 2, true, 0, out));
        } else {
            assert(request(id, 0, false, 0, out));
        }
        for (unsigned step = 0; step < 20; step++) {
            size_t n = request(id, step, step > 8, 2000, out);
            if (id == 1) assert(n == ESP_FARDRIVER_READ_REQUEST_LEN);
            if (id == 2) assert(n == 16 && out[7] == 0x40);
            if (id == 13 && step > 0) assert(n == 0);
            if (id == 14) assert(out[1] == 0xA2);
            if (id == 4 && step > 0) assert(out[3] == 0x20);
        }
        reset(id, NULL, 0);
    }
    for (int id = 101; id <= 110; id++) {
        reset(id, NULL, 0);
        if (id == 105) {
            assert(!request(id, 0, false, 0, out));
            reset(id, digits, sizeof(digits));
        }
        for (int j = 0; j < 10; j++) {
            size_t n = request(id, j, true, 0, out);
            assert((n > 0) == (id < 109));
            if (id == 106) assert(n == 9 && !memcmp(out, "stateread", 9));
            if (id == 102) assert(n == 7 && out[2] == 3);
        }
    }
    // Old FarDriver firmware: sum16, big endian, separate current and RPM pages.
    uint8_t voltage[16] = {0xaa, 1, 2, 0x58, 0, 4};
    voltage[14] = 1; voltage[15] = 9;
    reset(1, NULL, 0);
    assert(!decode(1, voltage, 7, v));
    assert(decode(1, voltage+7, 9, v) && v[MV] == 60000 && v[CENTI_A] == 100);
    uint8_t rpm[16] = {0xaa, 0, 0, 0, 0, 0, 0, 25};
    rpm[15] = 0xc3;
    assert(decode(1, rpm, 16, v) && v[MV] == INT_MIN && v[RPM] == 25 && v[GEAR]==3);
    assert(decode(1, voltage, 16, v) && v[GEAR]==INT_MIN);
    uint8_t hbb[] = "HBB123SOC100";
    assert(decode(109, hbb, sizeof(hbb)-1, v) && v[SOC] == 100 && v[MV] == INT_MIN);
    hbb[11] = '1';
    assert(!decode(109, hbb, sizeof(hbb)-1, v));
    uint8_t t[20] = {0x55, 0x14, 0x83, 0, 78, 0x17, 0x70};
    t[19] = 0xaa;
    reset(108, NULL, 0);
    assert(!decode(108, t, 13, v));
    assert(decode(108, t+13, 7, v) && v[MV] == 60000 && v[SOC] == 78);
    assert(!decode(108, t, 13, v));
    reset(108, NULL, 0);
    assert(!decode(108, t+13, 7, v));
    uint8_t x[25] = {0xec, 0x9f, 0, 65, 0x17, 0x70, 0, 10, 0x0b, 0xb8};
    x[14] = 30;
    for (unsigned i = 0; i < 24; i++) x[24] ^= x[i];
    reset(15, NULL, 0);
    assert(!decode(15, x, 18, v));
    assert(decode(15, x+18, 7, v) && v[RPM] == 100 && v[TEMP] == 25 && v[MV] == 60000);
    x[24] ^= 1;
    assert(!decode(15, x, 25, v));
    uint8_t dl[48] = {0, 1};
    dl[10] = 0x58; dl[11] = 2; dl[18] = 82; dl[46] = 0x10; dl[47] = 0x0e;
    assert(decode(110, dl, sizeof(dl), v) && v[SOC] == 82 && v[MV] == 60000);
    assert(!decode(110, dl, 47, v));
    puts("18 controller profiles, 10 battery extensions and synthetic frame checks passed");
}
