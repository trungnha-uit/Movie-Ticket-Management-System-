export async function readQrImage(file: File): Promise<string> {
	if (!file.size || file.size > 10 * 1024 * 1024) {
		throw new Error("Choose a PNG, JPEG or WebP image up to 10 MB.");
	}
	const bitmap = await createImageBitmap(file).catch(() => {
		throw new Error("The image could not be opened. Try a PNG, JPEG or WebP image.");
	});
	try {
		const { default: jsQR } = await import("jsqr");
		const scale = Math.min(1, 2048 / Math.max(bitmap.width, bitmap.height));
		const canvas = document.createElement("canvas");
		canvas.width = Math.max(1, Math.round(bitmap.width * scale));
		canvas.height = Math.max(1, Math.round(bitmap.height * scale));
		const context = canvas.getContext("2d");
		if (!context) throw new Error("Image decoding is unavailable. Enter the QR code manually.");
		context.fillStyle = "white";
		context.fillRect(0, 0, canvas.width, canvas.height);
		context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
		const { data, width, height } = context.getImageData(0, 0, canvas.width, canvas.height);
		const token = jsQR(data, width, height)?.data.trim();
		if (!token || token.length > 512) throw new Error("No valid ticket code found. Crop around the QR code or enter it manually.");
		return token;
	} finally {
		bitmap.close();
	}
}
