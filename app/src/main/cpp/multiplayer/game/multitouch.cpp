
#include "../main.h"
#include "multitouch.h"
#include "nv_event.h"
#include "../vendor/armhook/patch.h"
#include <string.h>

/* MultiTouch */

extern void AND_TouchEvent_hook(int type, int num, int posX, int posY);

void touch_event(int type, int num, int x, int y)
{
	// LOGI("touch_event: type %d | num %d | x %d | y %d", type, num, x, y);

	AND_TouchEvent_hook(type, num, x, y);
}

int lastNvEvent;
#include "..//nv_event.h"
int32_t(*NVEventGetNextEvent_hooked)(NVEvent* ev, int waitMSecs);

// v1.28 (boneco puxando pra tras sozinho): estado dos dedos ativos.
// Antes, ACTION_CANCEL virava UP so do primeiro dedo e os outros
// recebiam MOVE: o GTA nunca soltava esse dedo e o widget (joystick
// PED_MOVE) ficava preso na ultima direcao -- boneco andando sozinho
// pra tras depois de dialogo/gesto/notificacao cancelar o toque com
// 2+ dedos na tela. Agora cancel solta TODOS os dedos ativos, com a
// ultima posicao conhecida de cada um.
static bool s_touchActive[3] = {false, false, false};
static int s_touchX[3] = {0, 0, 0};
static int s_touchY[3] = {0, 0, 0};
// v1.28 ciclo2: hooks.cpp usa isto p/ nao abrir o mapa quando o POP
// veio de ACTION_CANCEL (cancelar nao e tocar no radar).
bool g_touchCancelInProgress = false;

static void DispatchTouch(int type, int num, int x, int y)
{
    ((void(*)(int, int, int, int))(g_libGTASA + (VER_x32 ? 0x00269740 + 1 : 0x31EC0C)))(type, num, x, y); // AND_TouchEvent
    if (num >= 0 && num < 3) {
        if (type == NV_MULTITOUCH_DOWN || type == NV_MULTITOUCH_MOVE) {
            s_touchActive[num] = true;
            s_touchX[num] = x;
            s_touchY[num] = y;
        } else if (type == NV_MULTITOUCH_UP) {
            s_touchActive[num] = false;
        }
    }
}

int32_t NVEventGetNextEvent_hook(NVEvent* ev, int waitMSecs)
{
    if(!ev)
        return 0;

    int32_t ret = NVEventGetNextEvent_hooked(ev, waitMSecs);

    lastNvEvent =  ev->m_type;

    NVEvent event;
    if(NVEventGetNextEvent(&event))
    {
        int type = event.m_data.m_multi.m_action & NV_MULTITOUCH_ACTION_MASK;
        int num = (event.m_data.m_multi.m_action & NV_MULTITOUCH_POINTER_MASK) >> NV_MULTITOUCH_POINTER_SHIFT;

        int xs[3] = {(int)event.m_data.m_multi.m_x1, (int)event.m_data.m_multi.m_x2, (int)event.m_data.m_multi.m_x3};
        int ys[3] = {(int)event.m_data.m_multi.m_y1, (int)event.m_data.m_multi.m_y2, (int)event.m_data.m_multi.m_y3};

        if (type == NV_MULTITOUCH_CANCEL)
        {
            // ACTION_CANCEL cancela o gesto inteiro (todos os dedos):
            // solta cada dedo ATIVO, nao so o primeiro. Ciclo2: dedo
            // inativo nao recebe UP sintetico (coordenada velha no
            // evento podia "clicar" num botao/radar sem dedo nenhum).
            g_touchCancelInProgress = true;
            for (int i = 0; i < 3; i++) {
                if (s_touchActive[i]) {
                    int x = (xs[i] || ys[i]) ? xs[i] : s_touchX[i];
                    int y = (xs[i] || ys[i]) ? ys[i] : s_touchY[i];
                    DispatchTouch(NV_MULTITOUCH_UP, i, x, y);
                }
            }
            g_touchCancelInProgress = false;
            return ret;
        }

        for (int i = 0; i < 3; i++) {
            if ((xs[i] || ys[i]) || num == i)
            {
                // Ciclo2: MOVE/UP de dedo que nunca deu DOWN (ou ja
                // soltou/cancelou) nao e reenviado nem marca o dedo
                // como ativo -- era caminho p/ widget preso de novo.
                if (num == i && type == NV_MULTITOUCH_DOWN)
                    DispatchTouch(type, i, xs[i], ys[i]);
                else if (num == i && type == NV_MULTITOUCH_UP && s_touchActive[i])
                    DispatchTouch(type, i, xs[i], ys[i]);
                else if (type == NV_MULTITOUCH_MOVE && s_touchActive[i])
                    DispatchTouch(NV_MULTITOUCH_MOVE, i, xs[i], ys[i]);
            }
        }
    }

    return ret;
}

int test_pointsArray[1000];
int test_pointersLibArray[1000];

void MultiTouch::initialize()
{
	LOGI("Initializing multi touch..");

    // 3 touch begin
    memset(test_pointsArray, 0, 999 * sizeof(int));
    CHook::Write(g_libGTASA + (VER_x32 ? 0x00679E90 : 0x851D38), &test_pointsArray);

    memset(test_pointersLibArray, 0, 999 * sizeof(int));
    CHook::Write(g_libGTASA + (VER_x32 ? 0x006D7178 : 0x8B5028), test_pointersLibArray);

    // 3 touch end
#if VER_x32
    CHook::WriteMemory(g_libGTASA + 0x0026B03C, (uintptr_t)"\x03\x20", 2); // OS_PointerGetNumber
    CHook::WriteMemory(g_libGTASA + 0x0026B046, (uintptr_t) "\x03\x28", 2); // OS_PointerGetType
    CHook::WriteMemory(g_libGTASA + 0x002700AC, (uintptr_t) "\x03\x28", 2); // LIB_PointerGetCoordinates
    CHook::WriteMemory(g_libGTASA + 0x00270118, (uintptr_t) "\x03\x28", 2); // LIB_PointerGetWheel
    CHook::WriteMemory(g_libGTASA + 0x00270164, (uintptr_t) "\x03\x28", 2); // LIB_PointerDoubleClicked
    CHook::WriteMemory(g_libGTASA + 0x002700F2, (uintptr_t) "\x03\x2A", 2); // LIB_PointerGetButton
#else
    CHook::WriteMemory(g_libGTASA + 0x320844, (uintptr_t)"\x60\x00\x80\x52", 4); // OS_PointerGetNumber
    CHook::WriteMemory(g_libGTASA + 0x320850, (uintptr_t) "\x1F\x0C\x00\x71", 4); // OS_PointerGetType
    CHook::WriteMemory(g_libGTASA + 0x326FEC, (uintptr_t) "\x1F\x0C\x00\x71", 4); // LIB_PointerGetCoordinates
    CHook::WriteMemory(g_libGTASA + 0x32706C, (uintptr_t) "\x1F\x0C\x00\x71", 4); // LIB_PointerGetWheel
    CHook::WriteMemory(g_libGTASA + 0x3270AC, (uintptr_t) "\x1F\x0C\x00\x71", 4); // LIB_PointerDoubleClicked
    CHook::WriteMemory(g_libGTASA + 0x327040, (uintptr_t) "\x1F\x0D\x00\x71", 4); // LIB_PointerGetButton
#endif

	// NVEventGetNextEvent
    CHook::InlineHook("_Z19NVEventGetNextEventP7NVEventi", NVEventGetNextEvent_hook, &NVEventGetNextEvent_hooked);
}