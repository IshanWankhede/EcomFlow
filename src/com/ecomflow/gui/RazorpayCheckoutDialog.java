package com.ecomflow.gui;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.exceptions.PaymentGatewayException;
import com.ecomflow.payment.PaymentResult;
import com.ecomflow.payment.PendingPayment;
import com.ecomflow.service.OrderService;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Window;
import javafx.util.Duration;

public final class RazorpayCheckoutDialog {
    private static final int COUNTDOWN_SECONDS = 5 * 60;
    private static final int APP_CLOSE_TIMEOUT_SECONDS = 3;

    private final MainApp app;
    private final OrderService orderService;
    private final PendingPayment pendingPayment;
    private final Window owner;
    private final BiConsumer<PaymentResult, Boolean> onFinished;
    private final Dialog<Void> dialog = new Dialog<>();
    private final AtomicBoolean active = new AtomicBoolean(true);
    private final AtomicBoolean cancellationInProgress = new AtomicBoolean();
    private final ScheduledExecutorService pollExecutor =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "razorpay-payment-poller");
                thread.setDaemon(true);
                return thread;
            });

    private final Label statusLabel = new Label("Waiting for payment...");
    private final Label countdownLabel = new Label();
    private final Button cancelButton = new Button("Cancel Payment");
    private ScheduledFuture<?> pollFuture;
    private Timeline countdown;
    private PauseTransition appCloseTimeout;
    private Task<PaymentResult> cancellationTask;
    private int remainingSeconds = COUNTDOWN_SECONDS;
    private boolean appCloseRequested;
    private boolean programmaticClose;

    public RazorpayCheckoutDialog(
            MainApp app,
            PendingPayment pendingPayment,
            Window owner,
            BiConsumer<PaymentResult, Boolean> onFinished) {
        this.app = app;
        this.orderService = app.getOrderService();
        this.pendingPayment = pendingPayment;
        this.owner = owner;
        this.onFinished = onFinished;
    }

    public void show() {
        dialog.setTitle("Razorpay Checkout — Order #" + pendingPayment.getOrderId());
        dialog.setHeaderText(null);
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setResizable(false);
        dialog.getDialogPane().getButtonTypes().clear();
        dialog.getDialogPane().getStyleClass().add("payment-dialog");
        GuiUtils.applyDialogStyles(dialog.getDialogPane());
        dialog.getDialogPane().setContent(buildContent());
        dialog.setOnCloseRequest(event -> {
            if (!programmaticClose) {
                event.consume();
                beginCancellation();
            }
        });
        dialog.setOnHidden(event -> stopDialogTimersAndPolling());

        app.setPendingPaymentCloseHandler(this::handleAppClose);
        dialog.show();
        startCountdown();
        startPolling();
    }

    private VBox buildContent() {
        VBox content = new VBox(14);
        content.getStyleClass().add("card");
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(20));

        Label title = new Label("Complete your payment");
        title.getStyleClass().add("heading-md");
        Label amount = new Label(String.format(
                java.util.Locale.ROOT, "₹%.2f", pendingPayment.getAmountInPaise() / 100.0));
        amount.getStyleClass().add("price-tag");
        Label orderId = new Label("Order #" + pendingPayment.getOrderId());
        orderId.getStyleClass().add("text-muted");

        ImageView qrView = new ImageView(createQrImage(pendingPayment.getShortUrl()));
        qrView.setFitWidth(300);
        qrView.setFitHeight(300);
        qrView.setPreserveRatio(true);
        StackPane qrFrame = new StackPane(qrView);
        qrFrame.setPadding(new Insets(10));
        qrFrame.setStyle("-fx-background-color: white; -fx-background-radius: 8px;");

        HBox timerRow = new HBox(8, new Label("Time remaining:"), countdownLabel);
        timerRow.setAlignment(Pos.CENTER);
        countdownLabel.getStyleClass().add("heading-md");
        updateCountdownLabel();
        statusLabel.getStyleClass().add("text-muted");
        statusLabel.setWrapText(true);

        Button openButton = new Button("Open payment page");
        openButton.getStyleClass().add("btn-primary");
        openButton.setOnAction(event -> app.getHostServices().showDocument(pendingPayment.getShortUrl()));

        Button copyButton = new Button("Copy link");
        copyButton.getStyleClass().add("btn-outline");
        copyButton.setOnAction(event -> {
            ClipboardContent clipboardContent = new ClipboardContent();
            clipboardContent.putString(pendingPayment.getShortUrl());
            Clipboard.getSystemClipboard().setContent(clipboardContent);
            statusLabel.setText("Payment link copied.");
        });

        cancelButton.getStyleClass().add("btn-danger-outline");
        cancelButton.setOnAction(event -> beginCancellation());
        HBox actions = new HBox(10, openButton, copyButton);
        actions.setAlignment(Pos.CENTER);

        content.getChildren().addAll(title, amount, orderId, qrFrame, timerRow, statusLabel, actions, cancelButton);
        return content;
    }

    private WritableImage createQrImage(String shortUrl) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 4);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        try {
            BitMatrix matrix = new QRCodeWriter().encode(
                    shortUrl, BarcodeFormat.QR_CODE, 300, 300, hints);
            WritableImage image = new WritableImage(matrix.getWidth(), matrix.getHeight());
            for (int y = 0; y < matrix.getHeight(); y++) {
                for (int x = 0; x < matrix.getWidth(); x++) {
                    image.getPixelWriter().setColor(
                            x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
                }
            }
            return image;
        } catch (WriterException exception) {
            throw new IllegalStateException("Could not render the Razorpay payment QR code.", exception);
        }
    }

    private void startCountdown() {
        countdown = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            if (!active.get() || cancellationInProgress.get()) {
                return;
            }
            remainingSeconds--;
            updateCountdownLabel();
            if (remainingSeconds <= 0) {
                statusLabel.setText("Time expired. Cancelling the payment link...");
                beginCancellation();
            }
        }));
        countdown.setCycleCount(Timeline.INDEFINITE);
        countdown.play();
    }

    private void updateCountdownLabel() {
        int minutes = Math.max(remainingSeconds, 0) / 60;
        int seconds = Math.max(remainingSeconds, 0) % 60;
        countdownLabel.setText(String.format("%02d:%02d", minutes, seconds));
    }

    private void startPolling() {
        if (!active.get() || cancellationInProgress.get()
                || (pollFuture != null && !pollFuture.isDone())) {
            return;
        }
        pollFuture = pollExecutor.scheduleWithFixedDelay(() -> {
            if (!active.get() || cancellationInProgress.get()) {
                return;
            }
            try {
                PaymentResult result = orderService.checkRazorpayPayment(pendingPayment.getOrderId());
                Platform.runLater(() -> handlePollResult(result));
            } catch (PaymentGatewayException | DataAccessException exception) {
                logFailure("Could not check Razorpay payment status", exception);
                Platform.runLater(() -> {
                    if (active.get() && !cancellationInProgress.get()) {
                        statusLabel.setText("Reconnecting... Your payment is still being checked.");
                    }
                });
            } catch (RuntimeException exception) {
                logFailure("Unexpected error while checking Razorpay payment status", exception);
                Platform.runLater(() -> {
                    if (active.get() && !cancellationInProgress.get()) {
                        statusLabel.setText("Reconnecting... Your payment is still being checked.");
                    }
                });
            }
        }, 4, 4, TimeUnit.SECONDS);
    }

    private void handlePollResult(PaymentResult result) {
        if (!active.get() || cancellationInProgress.get()) {
            return;
        }
        if (result.getStatus() == PaymentResult.Status.SUCCESS) {
            complete(result, false);
            return;
        }
        if (result.getStatus() == PaymentResult.Status.FAILED) {
            complete(result, false);
        } else {
            String message = result.getMessage();
            statusLabel.setText(message.toLowerCase(java.util.Locale.ROOT).contains("network timeout")
                    ? "Reconnecting... Your payment is still being checked."
                    : message);
        }
    }

    private void beginCancellation() {
        if (!active.get() || !cancellationInProgress.compareAndSet(false, true)) {
            return;
        }
        stopPolling();
        if (countdown != null) {
            countdown.stop();
        }
        closeDialogImmediately();

        cancellationTask = new Task<>() {
            @Override
            protected PaymentResult call() {
                return orderService.cancelRazorpayCheckout(pendingPayment.getOrderId());
            }
        };
        cancellationTask.setOnSucceeded(event -> {
            cancellationInProgress.set(false);
            if (appCloseRequested) {
                finishForAppClose();
                return;
            }
            PaymentResult result = cancellationTask.getValue();
            if (result.getStatus() == PaymentResult.Status.PENDING) {
                result = unconfirmedCancellationResult();
            }
            complete(result, true);
        });
        cancellationTask.setOnFailed(event -> {
            cancellationInProgress.set(false);
            Throwable failure = cancellationTask.getException();
            if (failure != null) {
                logFailure("Could not confirm Razorpay cancellation", failure);
            }
            if (appCloseRequested) {
                finishForAppClose();
                return;
            }
            complete(unconfirmedCancellationResult(), true);
        });
        cancellationTask.setOnCancelled(event -> {
            cancellationInProgress.set(false);
            logFailure(
                    "Razorpay cancellation task was cancelled before confirmation",
                    new java.util.concurrent.CancellationException(
                            "Cancellation task ended without confirming the payment link state."));
            if (appCloseRequested) {
                finishForAppClose();
            } else {
                complete(unconfirmedCancellationResult(), true);
            }
        });
        try {
            Thread thread = new Thread(cancellationTask, "razorpay-payment-cancel");
            thread.setDaemon(true);
            thread.start();
        } catch (RuntimeException exception) {
            cancellationInProgress.set(false);
            logFailure("Could not start Razorpay cancellation", exception);
            complete(unconfirmedCancellationResult(), true);
        }
    }

    private PaymentResult unconfirmedCancellationResult() {
        return new PaymentResult(
                PaymentResult.Status.FAILED,
                pendingPayment.getLinkId(),
                "We couldn't confirm the cancellation yet; your order will be reconciled automatically",
                pendingPayment.getLinkId(),
                null);
    }

    private void complete(PaymentResult result, boolean cancellationRequested) {
        if (!active.compareAndSet(true, false)) {
            return;
        }

        if (appCloseTimeout != null) {
            appCloseTimeout.stop();
        }
        try {
            stopBackgroundWork();
        } catch (RuntimeException exception) {
            logFailure("Could not stop Razorpay dialog background work", exception);
        } finally {
            programmaticClose = true;
            try {
                dialog.close();
            } catch (RuntimeException exception) {
                logFailure("Could not close Razorpay checkout dialog", exception);
            } finally {
                programmaticClose = false;
            }
        }
        if (appCloseRequested) {
            app.closeAfterPendingPaymentCancellation();
        } else {
            try {
                onFinished.accept(result, cancellationRequested);
            } catch (RuntimeException exception) {
                logFailure("Could not refresh the UI after Razorpay checkout", exception);
                GuiUtils.showError(
                        "Checkout Update",
                        "The payment dialog closed, but the page could not refresh. Reopen the page to see the latest status.");
            }
        }
    }

    private void closeDialogImmediately() {
        Window dialogWindow = null;
        try {
            if (dialog.getDialogPane().getScene() != null) {
                dialogWindow = dialog.getDialogPane().getScene().getWindow();
            }
        } catch (RuntimeException exception) {
            logFailure("Could not find Razorpay checkout window", exception);
        }

        if (dialogWindow != null) {
            try {
                dialogWindow.hide();
            } catch (RuntimeException exception) {
                logFailure("Could not hide Razorpay checkout window", exception);
            }
        }

        try {
            dialog.hide();
        } catch (RuntimeException exception) {
            logFailure("Could not hide Razorpay checkout dialog", exception);
        }
    }

    private void handleAppClose() {
        if (!active.get() || appCloseRequested) {
            return;
        }
        appCloseRequested = true;
        if (!cancellationInProgress.get()) {
            beginCancellation();
        }
        appCloseTimeout = new PauseTransition(Duration.seconds(APP_CLOSE_TIMEOUT_SECONDS));
        appCloseTimeout.setOnFinished(event -> {
            if (cancellationTask != null) {
                cancellationTask.cancel(true);
            }
            finishForAppClose();
        });
        appCloseTimeout.playFromStart();
    }

    private void finishForAppClose() {
        if (!active.compareAndSet(true, false)) {
            return;
        }
        if (appCloseTimeout != null) {
            appCloseTimeout.stop();
        }
        try {
            stopBackgroundWork();
        } catch (RuntimeException exception) {
            logFailure("Could not stop Razorpay dialog background work", exception);
        } finally {
            programmaticClose = true;
            try {
                dialog.close();
            } catch (RuntimeException exception) {
                logFailure("Could not close Razorpay checkout dialog", exception);
            } finally {
                programmaticClose = false;
            }
        }
        app.closeAfterPendingPaymentCancellation();
    }

    private void stopPolling() {
        if (pollFuture != null) {
            ScheduledFuture<?> currentPoll = pollFuture;
            pollFuture = null;
            currentPoll.cancel(true);
        }
    }

    private void stopBackgroundWork() {
        stopDialogTimersAndPolling();
        try {
            app.clearPendingPaymentCloseHandler();
        } catch (RuntimeException exception) {
            logFailure("Could not clear Razorpay app-close handler", exception);
        }
    }

    private void stopDialogTimersAndPolling() {
        if (countdown != null) {
            try {
                countdown.stop();
            } catch (RuntimeException exception) {
                logFailure("Could not stop Razorpay countdown", exception);
            }
        }
        try {
            stopPolling();
        } catch (RuntimeException exception) {
            logFailure("Could not cancel Razorpay payment poll", exception);
        }
        try {
            pollExecutor.shutdownNow();
        } catch (RuntimeException exception) {
            logFailure("Could not shut down Razorpay payment poller", exception);
        }
    }

    private void logFailure(String description, Throwable exception) {
        System.err.printf("%s for order #%d: %s%n",
                description, pendingPayment.getOrderId(), exception);
        exception.printStackTrace(System.err);
    }
}
