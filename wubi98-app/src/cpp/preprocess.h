/* Shared 64x64 preprocessing for Handwritten NCNN model. */
#ifndef HCCR_PREPROCESS_H
#define HCCR_PREPROCESS_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
#define HCCR_CANVAS_SIZE 64
#define HCCR_CONTENT_SIZE 56
#define HCCR_FG_THRESHOLD 220
int hccr_preprocess(const uint8_t* gray, int w, int h, float* out);
#ifdef __cplusplus
}
#endif
#endif
