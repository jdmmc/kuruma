package com.jdmmc.kurumamodcontrollerfeedback;

import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.FFIType;
import org.lwjgl.system.libffi.LibFFI;

import java.nio.ByteBuffer;

/**
 * ネイティブの関数 1 つを、LWJGL core の libffi で呼ぶ。
 *
 * <p><b>LWJGL のバインディングを使わずに C の関数を呼ぶための口。</b>1.20.1（LWJGL 3.3.1）・1.21.1（3.3.3）には
 * SDL のバインディングが無く、{@code JNI.invoke〜} は版ごとに持っている引数の組が違う。libffi なら
 * どんな引数の組でも呼べて、3.3.1 から今まで口が変わっていない。</p>
 *
 * <p>呼ぶたびに MemoryStack から引数の置き場を取るので、1 秒に数百回程度なら気にしなくてよい。</p>
 */
final class NativeFunction {

    /** 引数と戻り値の型。C の型に合わせる（{@code bool} は 1 バイト）。 */
    enum Type {
        VOID(LibFFI.ffi_type_void),
        BOOL(LibFFI.ffi_type_uint8),
        U8(LibFFI.ffi_type_uint8),
        S16(LibFFI.ffi_type_sint16),
        U16(LibFFI.ffi_type_uint16),
        S32(LibFFI.ffi_type_sint32),
        U32(LibFFI.ffi_type_uint32),
        PTR(LibFFI.ffi_type_pointer);

        final FFIType ffi;

        Type(FFIType ffi) {
            this.ffi = ffi;
        }
    }

    final String name;
    private final long address;
    private final Type result;
    private final Type[] args;
    /** libffi の呼び出しの記述。<b>GC 管理のバッファなので、参照を持ち続けること</b>（cif が中を指している）。 */
    private final FFICIF cif;
    @SuppressWarnings({"unused", "FieldCanBeLocal"})
    private final PointerBuffer argTypes;

    NativeFunction(String name, long address, Type result, Type... args) {
        this.name = name;
        this.address = address;
        this.result = result;
        this.args = args.clone();
        this.cif = FFICIF.create();
        if (args.length > 0) {
            argTypes = BufferUtils.createPointerBuffer(args.length);
            for (int i = 0; i < args.length; i++) {
                argTypes.put(i, args[i].ffi.address());
            }
        } else {
            argTypes = null;
        }
        int status = LibFFI.ffi_prep_cif(cif, LibFFI.FFI_DEFAULT_ABI, result.ffi, argTypes);
        if (status != LibFFI.FFI_OK) {
            throw new IllegalStateException("libffi で " + name + " を準備できませんでした: " + status);
        }
    }

    /**
     * 呼ぶ。引数は型に合わせて切り詰めて渡す（{@code BOOL} は 0 以外で true）。
     *
     * @return 戻り値。整数は型の幅で切り詰めたもの（{@code U16} は 0〜65535、{@code S32} は符号付き）、
     *         {@code BOOL} は 0 か 1、{@code VOID} は 0。{@code S16} は符号付き
     */
    long call(long... values) {
        if (values.length != args.length) {
            throw new IllegalArgumentException(name + " の引数の数が違います");
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // libffi は ffi_arg より小さい整数の戻り値も ffi_arg の幅で書く。8 バイトあれば足りる
            ByteBuffer ret = stack.calloc(16);
            PointerBuffer argValues = null;
            if (args.length > 0) {
                argValues = stack.mallocPointer(args.length);
                for (int i = 0; i < args.length; i++) {
                    ByteBuffer slot = stack.calloc(8);
                    switch (args[i]) {
                        case BOOL -> slot.put(0, (byte) (values[i] != 0 ? 1 : 0));
                        case U8 -> slot.put(0, (byte) values[i]);
                        case S16, U16 -> slot.putShort(0, (short) values[i]);
                        case S32, U32 -> slot.putInt(0, (int) values[i]);
                        case PTR -> slot.putLong(0, values[i]);
                        case VOID -> throw new IllegalStateException("void の引数は置けません");
                    }
                    argValues.put(i, org.lwjgl.system.MemoryUtil.memAddress(slot));
                }
            }
            LibFFI.ffi_call(cif, address, ret, argValues);
            // 対象はどれも little endian（x64・arm64）なので、下位のバイトから読めばよい
            return switch (result) {
                case VOID -> 0L;
                case BOOL -> (ret.get(0) & 0xFF) != 0 ? 1L : 0L;
                case U8 -> ret.get(0) & 0xFFL;
                case S16 -> ret.getShort(0);
                case U16 -> ret.getShort(0) & 0xFFFFL;
                case S32 -> ret.getInt(0);
                case U32 -> ret.getInt(0) & 0xFFFFFFFFL;
                case PTR -> ret.getLong(0);
            };
        }
    }
}
