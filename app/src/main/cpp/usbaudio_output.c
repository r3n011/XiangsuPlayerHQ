/*
 * usbaudio_output.c
 *
 * USB 音频独占输出（UAC1 / UAC2，等时 OUT + libusb）。
 *
 * 关键点：
 *   1. 渲染线程只写环形缓冲；native 独立线程负责等时传输，不在 Media3
 *      音频线程上阻塞。
 *   2. 按曲目源采样率重新协商 DAC 时钟（UAC1 / UAC2 SET_CUR），
 *      不再永远锁在描述符最高采样率。
 *   3. 每个等时包按「采样率 / 微帧」精确算帧数（余数累加），
 *      支持 16/24/32-bit 容器（容器大小由 DAC 的 alternate setting 决定）。
 *   4. 暂停时持续发送静音帧，避免 DAC 失锁/爆音。
 *   5. 暴露实际采样率/声道/容器位深/能力集/欠载计数。
 *   6. DoP 由上层打包成普通 PCM 容器，native 原样透传；bit-perfect 时不做音量缩放。
 *
 * JNI 类名保持 UsbAudioOutput，旧方法保留兼容。
 */

#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <pthread.h>
#include <time.h>
#include <errno.h>
#include <sched.h>

#include <libusb.h>

#include <jni.h>
#include <android/log.h>

#define LOG_TAG "UsbAudioOutput"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define USB_CLASS_AUDIO       0x01
#define USB_CLASS_VENDOR      0xFF
#define ISO_MASK              0x03
#define ISO_TRANSFER          0x01

#define CS_INTERFACE          0x24
#define SUBTYPE_AS_GENERAL    0x01
#define SUBTYPE_FORMAT_TYPE   0x02
#define SUBTYPE_CLOCK_SOURCE  0x0A

#define NUM_URBS              8
#define PACKETS_PER_URB       8
#define RING_CAPACITY         (2 * 1024 * 1024)
#define MAX_RATES             16

typedef struct {
    int iface;
    int alt;
    int ep;
    int max_packet_bytes;
    int channels;
    int subframe;
    int bit_resolution;
    int is_uac2;
    int clock_id;
    int rates[MAX_RATES];
    int rate_count;
    long max_frames_per_packet;
} stream_candidate;

typedef struct {
    struct libusb_transfer *xfr;
    unsigned char *buffer;
    int in_flight;
    int length;
} urb_slot;

/* ── 全局状态 ─────────────────────────────────────────────────────── */
static libusb_context *g_ctx = NULL;
static libusb_device_handle *g_devh = NULL;
static libusb_device *g_dev = NULL;

static int g_iface = -1;
static int g_alt = 0;
static int g_ep = 0;
static int g_max_packet = 0;
static int g_uac2 = 0;
static int g_clock_id = 0;
static int g_ac_iface = 0;

static int g_channels = 2;
static int g_subframe = 2;
static int g_rate = 48000;
static int g_bit_depth = 16;
static int g_fps = 8000;
static int g_packet_bytes = 0;

static volatile int g_running = 0;
static volatile int g_paused = 1;
static volatile int g_bit_perfect = 1;
static volatile float g_volume = 1.0f;

static urb_slot g_urbs[NUM_URBS];
static pthread_t g_usb_thread = (pthread_t) 0;
static pthread_t g_events_thread = (pthread_t) 0;
static volatile int g_usb_quit = 0;

/* SPSC 环形缓冲：producer = 渲染线程，consumer = USB 线程 */
static uint8_t g_ring[RING_CAPACITY];
static size_t g_ring_head = 0;
static size_t g_ring_tail = 0;
static pthread_mutex_t g_ring_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_ring_data = PTHREAD_COND_INITIALIZER;

static volatile int64_t g_played_frames = 0;
static volatile int64_t g_underruns = 0;
static volatile int64_t g_overruns = 0;
static volatile int64_t g_submit_errors = 0;
static volatile int64_t g_last_error = 0;

static pthread_mutex_t g_urb_lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_urb_free = PTHREAD_COND_INITIALIZER;
static pthread_mutex_t g_config_lock = PTHREAD_MUTEX_INITIALIZER;

/* ── 工具 ─────────────────────────────────────────────────────────── */

static int device_fps_for_speed(void) {
    enum libusb_speed speed = LIBUSB_SPEED_UNKNOWN;
    if (g_dev) speed = libusb_get_device_speed(g_dev);
    switch (speed) {
        case LIBUSB_SPEED_HIGH:
        case LIBUSB_SPEED_SUPER:
        case LIBUSB_SPEED_SUPER_PLUS:
            return 8000;
        default:
            return 1000;
    }
}

static inline size_t ring_used_locked(void) {
    return (g_ring_head + RING_CAPACITY - g_ring_tail) % RING_CAPACITY;
}

static size_t ring_write(const uint8_t *data, size_t length) {
    if (length == 0) return 0;
    pthread_mutex_lock(&g_ring_lock);
    size_t free_space = RING_CAPACITY - 1 - ring_used_locked();
    if (free_space == 0) {
        __atomic_add_fetch(&g_overruns, 1, __ATOMIC_RELAXED);
        pthread_mutex_unlock(&g_ring_lock);
        return 0;
    }
    size_t to_write = length < free_space ? length : free_space;
    size_t first = RING_CAPACITY - g_ring_head;
    if (to_write <= first) {
        memcpy(g_ring + g_ring_head, data, to_write);
        g_ring_head = (g_ring_head + to_write) % RING_CAPACITY;
    } else {
        memcpy(g_ring + g_ring_head, data, first);
        memcpy(g_ring, data + first, to_write - first);
        g_ring_head = to_write - first;
    }
    pthread_cond_signal(&g_ring_data);
    pthread_mutex_unlock(&g_ring_lock);
    return to_write;
}

static size_t ring_read(uint8_t *out, size_t length) {
    pthread_mutex_lock(&g_ring_lock);
    size_t used = ring_used_locked();
    size_t to_read = length < used ? length : used;
    if (to_read > 0) {
        size_t first = RING_CAPACITY - g_ring_tail;
        if (to_read <= first) {
            memcpy(out, g_ring + g_ring_tail, to_read);
            g_ring_tail = (g_ring_tail + to_read) % RING_CAPACITY;
        } else {
            memcpy(out, g_ring + g_ring_tail, first);
            memcpy(out + first, g_ring, to_read - first);
            g_ring_tail = to_read - first;
        }
    }
    pthread_mutex_unlock(&g_ring_lock);
    return to_read;
}

static void ring_flush(void) {
    pthread_mutex_lock(&g_ring_lock);
    g_ring_head = g_ring_tail = 0;
    pthread_mutex_unlock(&g_ring_lock);
}

/* 16/24/32-bit 整数样本音量缩放；bit-perfect 或 0 dB 时跳过。 */
static void apply_volume(uint8_t *buffer, int bytes, int channels) {
    float scale = g_volume;
    if (g_bit_perfect || scale <= 0.0f || scale > 0.9995f) return;
    if (scale > 1.0f) scale = 1.0f;

    int bytes_per_frame = bytes / (channels > 0 ? channels : 1);
    if (bytes_per_frame != 2 && bytes_per_frame != 3 && bytes_per_frame != 4) return;

    int total_samples = bytes / bytes_per_frame;
    for (int i = 0; i < total_samples; i++) {
        uint8_t *s = buffer + (size_t) i * bytes_per_frame;
        if (bytes_per_frame == 2) {
            int16_t v = (int16_t) (s[0] | (s[1] << 8));
            int32_t scaled = (int32_t) ((float) v * scale);
            if (scaled > 32767) scaled = 32767;
            if (scaled < -32768) scaled = -32768;
            s[0] = (uint8_t) (scaled & 0xFF);
            s[1] = (uint8_t) ((scaled >> 8) & 0xFF);
        } else if (bytes_per_frame == 3) {
            int32_t v = (int32_t) (s[0] | (s[1] << 8) | (s[2] << 16));
            if (v & 0x00800000) v |= (int32_t) 0xFF000000;
            int32_t scaled = (int32_t) ((float) v * scale);
            if (scaled > 8388607) scaled = 8388607;
            if (scaled < -8388608) scaled = -8388608;
            s[0] = (uint8_t) (scaled & 0xFF);
            s[1] = (uint8_t) ((scaled >> 8) & 0xFF);
            s[2] = (uint8_t) ((scaled >> 16) & 0xFF);
        } else {
            int32_t v = (int32_t) (s[0] | (s[1] << 8) | (s[2] << 16) | (s[3] << 24));
            int64_t scaled = (int64_t) ((double) v * (double) scale);
            if (scaled > 2147483647LL) scaled = 2147483647LL;
            if (scaled < -2147483648LL) scaled = -2147483648LL;
            int32_t out = (int32_t) scaled;
            s[0] = (uint8_t) (out & 0xFF);
            s[1] = (uint8_t) ((out >> 8) & 0xFF);
            s[2] = (uint8_t) ((out >> 16) & 0xFF);
            s[3] = (uint8_t) ((out >> 24) & 0xFF);
        }
    }
}

/* ── 描述符解析 ───────────────────────────────────────────────────── */

static void parse_alt_descriptor(const struct libusb_interface_descriptor *desc,
                                 int fps,
                                 stream_candidate *out) {
    memset(out, 0, sizeof(*out));
    out->iface = desc->bInterfaceNumber;
    out->alt = desc->bAlternateSetting;
    out->is_uac2 = (desc->bInterfaceProtocol == 0x20);
    out->channels = 0;
    out->subframe = 0;
    out->bit_resolution = 0;

    int pos = 0;
    while (pos + 3 <= desc->extra_length) {
        const unsigned char *d = desc->extra + pos;
        int blen = d[0];
        if (blen < 3 || pos + blen > desc->extra_length) break;
        if (d[1] != CS_INTERFACE) { pos += blen; continue; }
        int subtype = d[2];

        if (subtype == SUBTYPE_AS_GENERAL && blen >= 12) {
            /* UAC2: bTerminalLink, bDelay, bFormatTag(4), bmFormats(4), bNrChannels */
            out->channels = d[10];
            out->is_uac2 = 1;
        } else if (subtype == SUBTYPE_FORMAT_TYPE && blen >= 6 && d[3] == 0x01) {
            if (out->is_uac2) {
                int freq_type = d[6];
                if (blen >= 7) {
                    out->subframe = d[4];
                    out->bit_resolution = d[5];
                }
                if (freq_type > 0 && freq_type <= MAX_RATES && blen >= 7 + 4 * freq_type) {
                    for (int i = 0; i < freq_type; i++) {
                        const unsigned char *f = d + 7 + 4 * i;
                        out->rates[out->rate_count++] =
                                (int) (f[0] | (f[1] << 8) | (f[2] << 16) | (f[3] << 24));
                    }
                }
            } else if (blen >= 8) {
                out->channels = d[4];
                out->subframe = d[5];
                out->bit_resolution = d[6];
                int freq_type = d[7];
                if (freq_type > 0 && freq_type <= MAX_RATES && blen >= 8 + 3 * freq_type) {
                    for (int i = 0; i < freq_type; i++) {
                        const unsigned char *f = d + 8 + 3 * i;
                        out->rates[out->rate_count++] = f[0] | (f[1] << 8) | (f[2] << 16);
                    }
                }
            }
        }
        pos += blen;
    }

    if (out->channels <= 0) out->channels = 2;
    if (out->subframe <= 0) out->subframe = out->bit_resolution > 0 ? (out->bit_resolution + 7) / 8 : 2;
    if (out->bit_resolution <= 0) out->bit_resolution = out->subframe * 8;

    for (int ep = 0; ep < desc->bNumEndpoints; ep++) {
        const struct libusb_endpoint_descriptor *e = &desc->endpoint[ep];
        int dir_out = (e->bEndpointAddress & 0x80) == 0;
        int is_iso = (e->bmAttributes & ISO_MASK) == ISO_TRANSFER;
        if (!dir_out || !is_iso) continue;
        int packet = e->wMaxPacketSize & 0x07FF;
        int mult = ((e->wMaxPacketSize >> 11) & 0x03) + 1;
        out->ep = e->bEndpointAddress;
        out->max_packet_bytes = packet * mult;
        break;
    }

    if (out->max_packet_bytes > 0 && out->channels > 0 && out->subframe > 0) {
        out->max_frames_per_packet =
                ((long) out->max_packet_bytes * fps) / (out->channels * out->subframe);
    }
}

static int scan_clock_id(libusb_device *dev) {
    struct libusb_config_descriptor *config = NULL;
    int clock_id = 0;
    if (libusb_get_active_config_descriptor(dev, &config) < 0 &&
        libusb_get_config_descriptor(dev, 0, &config) < 0) {
        return 0;
    }
    for (int i = 0; i < config->bNumInterfaces && clock_id == 0; i++) {
        const struct libusb_interface *intf = &config->interface[i];
        for (int alt = 0; alt < intf->num_altsetting && clock_id == 0; alt++) {
            const struct libusb_interface_descriptor *desc = &intf->altsetting[alt];
            if (desc->bInterfaceClass != USB_CLASS_AUDIO || desc->bInterfaceSubClass != 0x01) continue;
            int pos = 0;
            while (pos + 3 <= desc->extra_length) {
                const unsigned char *d = desc->extra + pos;
                int blen = d[0];
                if (blen < 3 || pos + blen > desc->extra_length) break;
                if (d[1] == CS_INTERFACE && d[2] == SUBTYPE_CLOCK_SOURCE) {
                    clock_id = d[3];
                    break;
                }
                pos += blen;
            }
        }
    }
    libusb_free_config_descriptor(config);
    return clock_id;
}

static int select_stream_candidate(libusb_device *dev, int fps, int rate,
                                   int preferred_subframe, stream_candidate *out) {
    struct libusb_config_descriptor *config = NULL;
    if (libusb_get_active_config_descriptor(dev, &config) < 0 &&
        libusb_get_config_descriptor(dev, 0, &config) < 0) {
        return -1;
    }

    stream_candidate best;
    memset(&best, 0, sizeof(best));
    long best_score = -1;
    int have = 0;

    for (int i = 0; i < config->bNumInterfaces; i++) {
        const struct libusb_interface *intf = &config->interface[i];
        for (int alt = 0; alt < intf->num_altsetting; alt++) {
            const struct libusb_interface_descriptor *desc = &intf->altsetting[alt];
            if (desc->bInterfaceClass != USB_CLASS_AUDIO &&
                desc->bInterfaceClass != USB_CLASS_VENDOR) continue;

            stream_candidate cand;
            parse_alt_descriptor(desc, fps, &cand);
            if (cand.ep == 0 || cand.max_packet_bytes <= 0) continue;
            if (rate > 0 && cand.max_frames_per_packet < rate) continue;

            long score = 0;
            if (preferred_subframe > 0 && cand.subframe == preferred_subframe) score += 1000000;
            if (alt != 0) score += 100000;
            if (rate > 0) score += 100000 - (cand.max_frames_per_packet - rate);
            else score += cand.max_frames_per_packet;
            score -= cand.subframe;

            if (!have || score > best_score) {
                best = cand;
                best_score = score;
                have = 1;
            }
        }
    }

    libusb_free_config_descriptor(config);
    if (!have) return -1;
    *out = best;
    return 0;
}

static void send_sample_rate(int rate) {
    if (!g_devh || rate <= 0) return;

    if (g_uac2 && g_clock_id > 0) {
        unsigned char data[4];
        data[0] = (unsigned char) (rate & 0xFF);
        data[1] = (unsigned char) ((rate >> 8) & 0xFF);
        data[2] = (unsigned char) ((rate >> 16) & 0xFF);
        data[3] = (unsigned char) ((rate >> 24) & 0xFF);
        int rc = libusb_control_transfer(
                g_devh, 0x21, 0x01, (uint16_t) (0x01 << 8),
                (uint16_t) (((g_clock_id & 0xFF) << 8) | (g_ac_iface & 0xFF)),
                data, 4, 300);
        if (rc >= 0) {
            LOGD("UAC2 SET_CUR sample rate = %d Hz (clock %d)", rate, g_clock_id);
            return;
        }
        LOGD("UAC2 SET_CUR failed: %s; falling back to UAC1", libusb_error_name(rc));
    }

    unsigned char data[3];
    data[0] = (unsigned char) (rate & 0xFF);
    data[1] = (unsigned char) ((rate >> 8) & 0xFF);
    data[2] = (unsigned char) ((rate >> 16) & 0xFF);
    int rc = libusb_control_transfer(
            g_devh, 0x22, 0x01, 0x0100, (uint16_t) g_ep, data, 3, 300);
    if (rc < 0) {
        rc = libusb_control_transfer(
                g_devh, 0x21, 0x01, 0x0100, (uint16_t) g_iface, data, 3, 300);
    }
    if (rc < 0) {
        LOGW("SET_CUR sampling freq %d failed: %s (fixed-rate DAC?)",
             rate, libusb_error_name(rc));
    } else {
        LOGD("UAC1 SET_CUR sample rate = %d Hz", rate);
    }
}

/* ── URB 生命周期 ─────────────────────────────────────────────────── */

static void LIBUSB_CALL urb_callback(struct libusb_transfer *xfr) {
    int slot = (int) (intptr_t) xfr->user_data;
    if (xfr->status != LIBUSB_TRANSFER_COMPLETED && xfr->status != LIBUSB_TRANSFER_CANCELLED) {
        __atomic_add_fetch(&g_submit_errors, 1, __ATOMIC_RELAXED);
        g_last_error = xfr->status;
    }
    if (slot >= 0 && slot < NUM_URBS) {
        pthread_mutex_lock(&g_urb_lock);
        g_urbs[slot].in_flight = 0;
        pthread_cond_signal(&g_urb_free);
        pthread_mutex_unlock(&g_urb_lock);
    }
}

static void free_urbs(void) {
    /* 先取消所有在途传输并等待回收，再释放内存 */
    pthread_mutex_lock(&g_urb_lock);
    int pending = 0;
    for (int i = 0; i < NUM_URBS; i++) {
        if (g_urbs[i].xfr && g_urbs[i].in_flight) {
            libusb_cancel_transfer(g_urbs[i].xfr);
            pending++;
        }
    }
    pthread_mutex_unlock(&g_urb_lock);

    struct timespec deadline;
    clock_gettime(CLOCK_REALTIME, &deadline);
    deadline.tv_sec += 1;
    while (pending > 0) {
        if (!g_ctx) break;
        struct timeval tv = {0, 20 * 1000};
        libusb_handle_events_timeout_completed(g_ctx, &tv, NULL);
        pthread_mutex_lock(&g_urb_lock);
        pending = 0;
        for (int i = 0; i < NUM_URBS; i++) {
            if (g_urbs[i].xfr && g_urbs[i].in_flight) pending++;
        }
        pthread_mutex_unlock(&g_urb_lock);
        struct timespec now;
        clock_gettime(CLOCK_REALTIME, &now);
        if (now.tv_sec > deadline.tv_sec) break;
    }

    for (int i = 0; i < NUM_URBS; i++) {
        if (g_urbs[i].xfr) {
            libusb_free_transfer(g_urbs[i].xfr);
            g_urbs[i].xfr = NULL;
        }
        free(g_urbs[i].buffer);
        g_urbs[i].buffer = NULL;
        g_urbs[i].in_flight = 0;
    }
}

static int alloc_urbs(void) {
    int packet_bytes = g_packet_bytes > 0 ? g_packet_bytes : 4096;
    int length = packet_bytes * PACKETS_PER_URB;
    for (int i = 0; i < NUM_URBS; i++) {
        g_urbs[i].buffer = (unsigned char *) calloc(1, (size_t) length);
        if (!g_urbs[i].buffer) return -1;
        g_urbs[i].xfr = libusb_alloc_transfer(PACKETS_PER_URB);
        if (!g_urbs[i].xfr) return -1;
        libusb_fill_iso_transfer(
                g_urbs[i].xfr, g_devh, (unsigned char) g_ep,
                g_urbs[i].buffer, length, PACKETS_PER_URB,
                urb_callback, (void *) (intptr_t) i, 500);
        g_urbs[i].length = length;
        g_urbs[i].in_flight = 0;
    }
    return 0;
}

static void fill_packet(uint8_t *dst, int frames) {
    int frame_bytes = g_channels * g_subframe;
    int bytes = frames * frame_bytes;
    memset(dst, 0, (size_t) bytes);
    if (g_paused) return;

    size_t got = ring_read(dst, (size_t) bytes);
    if (got < (size_t) bytes) {
        __atomic_add_fetch(&g_underruns, 1, __ATOMIC_RELAXED);
        memset(dst + got, 0, (size_t) (bytes - got));
    }
    g_played_frames += (int64_t) (got / (frame_bytes > 0 ? frame_bytes : 1));
    apply_volume(dst, bytes, g_channels);
}

static void *usb_thread_func(void *arg) {
    (void) arg;
    int remainder_acc = 0;
    struct sched_param sp;
    sp.sched_priority = 2;
    pthread_setschedparam(pthread_self(), SCHED_FIFO, &sp);

    LOGD("usb_thread: start (rate=%d ch=%d sub=%d fps=%d pkt=%d)",
         g_rate, g_channels, g_subframe, g_fps, g_packet_bytes);

    while (!g_usb_quit) {
        int slot = -1;
        pthread_mutex_lock(&g_urb_lock);
        for (int i = 0; i < NUM_URBS; i++) {
            if (!g_urbs[i].in_flight) { slot = i; break; }
        }
        if (slot < 0) {
            struct timespec ts;
            clock_gettime(CLOCK_REALTIME, &ts);
            ts.tv_nsec += 20L * 1000L * 1000L;
            if (ts.tv_nsec >= 1000000000L) { ts.tv_sec++; ts.tv_nsec -= 1000000000L; }
            pthread_cond_timedwait(&g_urb_free, &g_urb_lock, &ts);
            pthread_mutex_unlock(&g_urb_lock);
            continue;
        }
        g_urbs[slot].in_flight = 1;
        pthread_mutex_unlock(&g_urb_lock);

        struct libusb_transfer *xfr = g_urbs[slot].xfr;
        int frame_bytes = g_channels * g_subframe;
        int max_frames = frame_bytes > 0 ? g_packet_bytes / frame_bytes : 1;
        int offset = 0;

        for (int p = 0; p < PACKETS_PER_URB; p++) {
            int base = g_rate / g_fps;
            remainder_acc += g_rate % g_fps;
            if (remainder_acc >= g_fps) { remainder_acc -= g_fps; base += 1; }
            if (base <= 0) base = 1;
            if (base > max_frames) base = max_frames;
            int bytes = base * frame_bytes;
            fill_packet(g_urbs[slot].buffer + offset, base);
            xfr->iso_packet_desc[p].length = (unsigned int) bytes;
            offset += bytes;
        }
        xfr->length = offset;

        int rc = libusb_submit_transfer(xfr);
        if (rc < 0) {
            __atomic_add_fetch(&g_submit_errors, 1, __ATOMIC_RELAXED);
            g_last_error = rc;
            pthread_mutex_lock(&g_urb_lock);
            g_urbs[slot].in_flight = 0;
            pthread_mutex_unlock(&g_urb_lock);
            usleep(2000);
        }
    }

    LOGD("usb_thread: exit");
    return NULL;
}

static void *events_thread_func(void *arg) {
    (void) arg;
    struct timeval tv;
    while (!g_usb_quit) {
        tv.tv_sec = 0;
        tv.tv_usec = 100 * 1000;
        int rc = libusb_handle_events_timeout_completed(g_ctx, &tv, NULL);
        if (rc < 0 && rc != LIBUSB_ERROR_INTERRUPTED) usleep(5 * 1000);
    }
    return NULL;
}

static int start_usb_thread(void) {
    g_usb_quit = 0;
    if (alloc_urbs() < 0) {
        LOGE("alloc_urbs failed");
        free_urbs();
        return -1;
    }
    if (pthread_create(&g_events_thread, NULL, events_thread_func, NULL) != 0) {
        LOGE("pthread_create(events) failed");
        free_urbs();
        return -1;
    }
    if (pthread_create(&g_usb_thread, NULL, usb_thread_func, NULL) != 0) {
        LOGE("pthread_create(usb) failed");
        g_usb_quit = 1;
        pthread_join(g_events_thread, NULL);
        g_events_thread = (pthread_t) 0;
        free_urbs();
        return -1;
    }
    return 0;
}

static void stop_usb_thread(void) {
    if (g_usb_thread) {
        g_usb_quit = 1;
        pthread_mutex_lock(&g_urb_lock);
        pthread_cond_broadcast(&g_urb_free);
        pthread_mutex_unlock(&g_urb_lock);
        pthread_join(g_usb_thread, NULL);
        g_usb_thread = (pthread_t) 0;
    }
    if (g_events_thread) {
        pthread_join(g_events_thread, NULL);
        g_events_thread = (pthread_t) 0;
    }
    free_urbs();
}

/* ── 配置应用 ─────────────────────────────────────────────────────── */

static int apply_candidate(const stream_candidate *cand, int rate) {
    if (!g_devh || !cand) return -1;

    int changed = (g_iface != cand->iface || g_alt != cand->alt);
    if (changed && g_iface >= 0) {
        libusb_release_interface(g_devh, g_iface);
    }

    g_iface = cand->iface;
    g_alt = cand->alt;
    g_ep = cand->ep;
    g_max_packet = cand->max_packet_bytes;
    g_channels = cand->channels;
    g_subframe = cand->subframe;
    g_bit_depth = cand->bit_resolution;
    g_uac2 = cand->is_uac2;
    if (cand->clock_id > 0) g_clock_id = cand->clock_id;

    if (changed || g_iface < 0) {
        libusb_set_auto_detach_kernel_driver(g_devh, 1);
        int rc = libusb_claim_interface(g_devh, g_iface);
        if (rc < 0) {
            LOGE("claim interface %d failed: %s", g_iface, libusb_error_name(rc));
            return -1;
        }
        if (g_alt != 0) {
            rc = libusb_set_interface_alt_setting(g_devh, g_iface, g_alt);
            if (rc < 0) LOGW("set alt %d failed: %s", g_alt, libusb_error_name(rc));
        }
    }

    int target_rate = rate;
    if (target_rate <= 0) {
        target_rate = 48000;
        for (int i = 0; i < cand->rate_count; i++) {
            if (cand->rates[i] > target_rate) target_rate = cand->rates[i];
        }
        if (cand->max_frames_per_packet > 0 && cand->max_frames_per_packet < target_rate) {
            target_rate = (int) cand->max_frames_per_packet;
        }
    }
    g_rate = target_rate;
    g_fps = device_fps_for_speed();

    int frame_bytes = g_channels * g_subframe;
    int typical_frames = (g_rate + g_fps - 1) / g_fps + 1;
    g_packet_bytes = typical_frames * frame_bytes;

    send_sample_rate(g_rate);
    LOGD("applied: iface=%d alt=%d ep=%02xh ch=%d sub=%d rate=%d fps=%d max_pkt=%d",
         g_iface, g_alt, g_ep, g_channels, g_subframe, g_rate, g_fps, g_max_packet);
    return 0;
}

/* ── JNI ──────────────────────────────────────────────────────────── */

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeSetup(
        JNIEnv *env, jobject thiz, jint fd) {
    (void) env; (void) thiz;
    if (g_running) return JNI_TRUE;

    pthread_mutex_lock(&g_config_lock);
    libusb_set_option(NULL, LIBUSB_OPTION_NO_DEVICE_DISCOVERY, NULL);
    if (libusb_init(&g_ctx) < 0) {
        LOGE("libusb_init failed");
        g_ctx = NULL;
        pthread_mutex_unlock(&g_config_lock);
        return JNI_FALSE;
    }
    libusb_set_debug(g_ctx, LIBUSB_LOG_LEVEL_WARNING);

    if (libusb_wrap_sys_device(g_ctx, (intptr_t) fd, &g_devh) < 0 || !g_devh) {
        LOGE("libusb_wrap_sys_device failed");
        libusb_exit(g_ctx);
        g_ctx = NULL;
        pthread_mutex_unlock(&g_config_lock);
        return JNI_FALSE;
    }
    g_dev = libusb_get_device(g_devh);
    g_clock_id = scan_clock_id(g_dev);

    stream_candidate cand;
    if (select_stream_candidate(g_dev, device_fps_for_speed(), 0, 0, &cand) < 0 ||
        apply_candidate(&cand, 0) < 0) {
        LOGE("no usable USB audio stream");
        libusb_close(g_devh);
        g_devh = NULL;
        libusb_exit(g_ctx);
        g_ctx = NULL;
        pthread_mutex_unlock(&g_config_lock);
        return JNI_FALSE;
    }

    g_paused = 1;
    if (start_usb_thread() < 0) {
        libusb_release_interface(g_devh, g_iface);
        libusb_close(g_devh);
        g_devh = NULL;
        libusb_exit(g_ctx);
        g_ctx = NULL;
        pthread_mutex_unlock(&g_config_lock);
        return JNI_FALSE;
    }

    g_running = 1;
    pthread_mutex_unlock(&g_config_lock);
    LOGD("USB audio output ready (rate=%d ch=%d sub=%d)", g_rate, g_channels, g_subframe);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeConfigure(
        JNIEnv *env, jobject thiz, jint rate, jint channels, jint bytesPerSample) {
    (void) env; (void) thiz;
    if (!g_running || !g_devh) return JNI_FALSE;

    pthread_mutex_lock(&g_config_lock);
    if (rate == g_rate &&
        (channels <= 0 || channels == g_channels) &&
        (bytesPerSample <= 0 || bytesPerSample == g_subframe)) {
        pthread_mutex_unlock(&g_config_lock);
        return JNI_TRUE;
    }

    stop_usb_thread();
    ring_flush();

    stream_candidate cand;
    int fps = device_fps_for_speed();
    int ok = 0;
    if (select_stream_candidate(g_dev, fps, rate, bytesPerSample, &cand) == 0 &&
        apply_candidate(&cand, rate) == 0) {
        ok = 1;
    } else if (select_stream_candidate(g_dev, fps, 0, bytesPerSample, &cand) == 0 &&
               apply_candidate(&cand, rate) == 0) {
        ok = 1;
    }

    if (start_usb_thread() < 0) ok = 0;
    pthread_mutex_unlock(&g_config_lock);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeWritePcm(
        JNIEnv *env, jobject thiz, jbyteArray data) {
    (void) thiz;
    if (!g_running) return JNI_FALSE;
    jsize len = (*env)->GetArrayLength(env, data);
    if (len <= 0) return JNI_FALSE;
    jbyte *bytes = (*env)->GetByteArrayElements(env, data, NULL);
    if (!bytes) return JNI_FALSE;
    size_t written = ring_write((const uint8_t *) bytes, (size_t) len);
    (*env)->ReleaseByteArrayElements(env, data, bytes, JNI_ABORT);
    return written > 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeSetPaused(
        JNIEnv *env, jobject thiz, jboolean paused) {
    (void) env; (void) thiz;
    g_paused = paused ? 1 : 0;
    if (!g_paused) pthread_cond_signal(&g_ring_data);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeFlush(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    ring_flush();
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeSetVolume(
        JNIEnv *env, jobject thiz, jfloat volume, jboolean bitPerfect) {
    (void) env; (void) thiz;
    g_volume = volume;
    g_bit_perfect = bitPerfect ? 1 : 0;
    return JNI_TRUE;
}

JNIEXPORT jlong JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetPlayedFrames(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return (jlong) g_played_frames;
}

JNIEXPORT jint JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetBufferedBytes(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    pthread_mutex_lock(&g_ring_lock);
    int used = (int) ring_used_locked();
    pthread_mutex_unlock(&g_ring_lock);
    return used;
}

JNIEXPORT jint JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetSampleRate(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return g_rate;
}

JNIEXPORT jint JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetChannels(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return g_channels;
}

JNIEXPORT jint JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetSubframeSize(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return g_subframe;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeIsActive(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    return g_running ? JNI_TRUE : JNI_FALSE;
}

/* 统计：[0]=underruns [1]=overruns [2]=submitErrors [3]=lastError */
JNIEXPORT jlongArray JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetStats(
        JNIEnv *env, jobject thiz) {
    (void) thiz;
    jlong values[4];
    values[0] = g_underruns;
    values[1] = g_overruns;
    values[2] = g_submit_errors;
    values[3] = g_last_error;
    jlongArray result = (*env)->NewLongArray(env, 4);
    if (result) (*env)->SetLongArrayRegion(env, result, 0, 4, values);
    return result;
}

/* 能力集：[0]=uac2 [1]=bits [2]=rateCount [3..]=rates */
JNIEXPORT jintArray JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeGetCapabilities(
        JNIEnv *env, jobject thiz) {
    (void) thiz;
    if (!g_dev) return (*env)->NewIntArray(env, 0);

    stream_candidate cand;
    if (select_stream_candidate(g_dev, device_fps_for_speed(), 0, 0, &cand) < 0) {
        return (*env)->NewIntArray(env, 0);
    }
    int count = 3 + (cand.rate_count > MAX_RATES ? MAX_RATES : cand.rate_count);
    jint values[3 + MAX_RATES];
    values[0] = cand.is_uac2 ? 1 : 0;
    values[1] = cand.bit_resolution;
    values[2] = cand.rate_count;
    for (int i = 0; i < cand.rate_count && i < MAX_RATES; i++) values[3 + i] = cand.rates[i];

    jintArray result = (*env)->NewIntArray(env, count);
    if (result) (*env)->SetIntArrayRegion(env, result, 0, count, values);
    return result;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeStop(
        JNIEnv *env, jobject thiz) {
    (void) env; (void) thiz;
    pthread_mutex_lock(&g_config_lock);
    if (!g_running && !g_devh) {
        pthread_mutex_unlock(&g_config_lock);
        return JNI_TRUE;
    }
    g_running = 0;
    g_paused = 1;
    stop_usb_thread();
    ring_flush();
    if (g_devh && g_iface >= 0) libusb_release_interface(g_devh, g_iface);
    g_iface = -1;
    if (g_devh) {
        libusb_close(g_devh);
        g_devh = NULL;
    }
    g_dev = NULL;
    if (g_ctx) {
        libusb_exit(g_ctx);
        g_ctx = NULL;
    }
    pthread_mutex_unlock(&g_config_lock);
    LOGD("USB audio output stopped");
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeClose(
        JNIEnv *env, jobject thiz) {
    return Java_com_theveloper_pixelplay_data_service_usb_UsbAudioOutput_nativeStop(env, thiz);
}
