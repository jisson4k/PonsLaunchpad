// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

interface IERC20 {
    function balanceOf(address account) external view returns (uint256);
    function allowance(address owner, address spender) external view returns (uint256);
    function transfer(address to, uint256 value) external returns (bool);
    function approve(address spender, uint256 value) external returns (bool);
}

interface IAaveV3Pool {
    function flashLoanSimple(
        address receiverAddress,
        address asset,
        uint256 amount,
        bytes calldata params,
        uint16 referralCode
    ) external;
}

interface IBalancerVault {
    function flashLoan(
        address recipient,
        address[] memory tokens,
        uint256[] memory amounts,
        bytes memory userData
    ) external;
}

interface IMorphoBlue {
    function flashLoan(
        address token,
        uint256 assets,
        bytes calldata data
    ) external;
}

interface IUniV4PoolManager {
    function unlock(bytes calldata data) external returns (bytes memory);
    function take(address currency, address to, uint256 amount) external;
    function sync(address currency) external;
    function settle() external payable returns (uint256);
}

/// @title FlashExecutor
/// @notice Non-upgradeable, owner-only atomic flash loan executor with allowlisted targets,
///         per-step approval reset, initiator & caller verification, reentrancy guard,
///         and strict minProfit enforcement. No delegatecall, no selfdestruct, no proxy.
///         The account that deploys the contract is the owner, and the owner is the signer:
///         every profit and every leftover balance is swept to the owner at the end of run().
contract FlashExecutor {
    enum LenderKind {
        AAVE_V3,
        BALANCER_V2,
        MORPHO_BLUE,
        UNIV4_POOL_MANAGER
    }

    /// @notice One call made by the executor. When useFullBalance is true the executor reads
    ///         balanceOf(approveToken) of itself right before the call and writes that amount as a
    ///         32-byte word into data at amountOffset, so the leg spends exactly what the previous
    ///         leg delivered (no minimum-output haircut, no leftover dust). amountOffset is the byte
    ///         offset from the start of data (selector included). Verified router offsets:
    ///         - Uniswap V3 SwapRouter02 exactInputSingle: amountIn word index 4 -> 4 + 4*32 = 132
    ///           (Uniswap/swap-router-contracts IV3SwapRouter.sol ExactInputSingleParams)
    ///         - Uniswap V3 SwapRouter02 exactInput((bytes,address,uint256,uint256)): selector 4 +
    ///           outer tuple offset 32 + path offset 32 + recipient 32 = 100 (selector 0xb858183f,
    ///           present in live SwapRouter02 bytecode; IV3SwapRouter.sol ExactInputParams)
    struct Step {
        address target;
        address approveToken;
        address approveSpender;
        uint256 approveAmount;
        bool useFullBalance;
        uint256 amountOffset;
        bytes data;
    }

    address public immutable owner;
    mapping(address => bool) public allowedTargets;

    address private activeLender;
    bool private inFlash;

    error NotOwner();
    error Reentrant();
    error InvalidLender();
    error InvalidInitiator();
    error ZeroAmount();
    error TargetNotAllowed(address target);
    error InvalidAmountOffset();
    error ZeroBalance();
    error StepFailed(uint256 index, bytes reason);
    error InsufficientProfit(uint256 actual, uint256 minRequired);
    error TransferFailed();

    event TargetAllowed(address indexed target, bool allowed);
    event FlashExecuted(address indexed lender, LenderKind kind, address indexed asset, uint256 amount, uint256 profit);

    /// @notice Executor ABI version. Legacy builds without this function are version 1;
    ///         version 2 adds the per-step full-balance sizing flag; version 3
    ///         (flash-v1.5.0) grants per-call exact approvals and resets them to 0
    ///         right after each router call (no permanent max approval).
    function executorVersion() external pure returns (uint256) {
        return 4;
    }

    modifier onlyOwner() {
        if (msg.sender != owner) revert NotOwner();
        _;
    }

    /// @param initialAllowedTargets targets allowlisted atomically in the constructor (one deploy tx).
    constructor(address[] memory initialAllowedTargets) {
        owner = msg.sender;
        for (uint256 i = 0; i < initialAllowedTargets.length; i++) {
            allowedTargets[initialAllowedTargets[i]] = true;
            emit TargetAllowed(initialAllowedTargets[i], true);
        }
    }

    function setAllowedTarget(address target, bool allowed) external onlyOwner {
        allowedTargets[target] = allowed;
        emit TargetAllowed(target, allowed);
    }

    function setAllowedTargets(address[] calldata targets, bool allowed) external onlyOwner {
        for (uint256 i = 0; i < targets.length; i++) {
            allowedTargets[targets[i]] = allowed;
            emit TargetAllowed(targets[i], allowed);
        }
    }

    /// @notice Executes an atomic flash loan via Aave V3/Spark, Balancer V2, Morpho Blue, or Uniswap v4 PoolManager.
    ///         At the end, the whole asset balance held by this contract (profit and leftovers) is swept to the owner.
    function run(
        address lender,
        LenderKind kind,
        address asset,
        uint256 amount,
        Step[] calldata steps,
        uint256 minProfit
    ) external onlyOwner returns (uint256 profit) {
        if (inFlash) revert Reentrant();
        if (lender == address(0) || asset == address(0)) revert InvalidLender();
        if (amount == 0) revert ZeroAmount();

        inFlash = true;
        activeLender = lender;

        uint256 beforeBal = IERC20(asset).balanceOf(address(this));
        bytes memory encoded = abi.encode(asset, amount, steps);

        if (kind == LenderKind.AAVE_V3) {
            IAaveV3Pool(lender).flashLoanSimple(address(this), asset, amount, encoded, 0);
        } else if (kind == LenderKind.BALANCER_V2) {
            address[] memory tokens = new address[](1);
            uint256[] memory amounts = new uint256[](1);
            tokens[0] = asset;
            amounts[0] = amount;
            IBalancerVault(lender).flashLoan(address(this), tokens, amounts, encoded);
        } else if (kind == LenderKind.MORPHO_BLUE) {
            IMorphoBlue(lender).flashLoan(asset, amount, encoded);
        } else {
            IUniV4PoolManager(lender).unlock(encoded);
        }

        inFlash = false;
        activeLender = address(0);

        uint256 afterBal = IERC20(asset).balanceOf(address(this));
        // Contract end check: the contract must hold at least loan + fee + minProfit after the
        // flash loan is repaid. profit = afterBal - beforeBal represents the net gain (final out
        // minus loan minus fee). If profit < minProfit the trade lost money or did not clear
        // the safety margin, so revert and leave no state change.
        profit = afterBal > beforeBal ? afterBal - beforeBal : 0;
        if (profit < minProfit) revert InsufficientProfit(profit, minProfit);

        // Sweep everything (profit and any leftover balance) to the owner = the signer.
        if (afterBal > 0) {
            _safeTransfer(asset, owner, afterBal);
        }
        emit FlashExecuted(lender, kind, asset, amount, profit);
    }

    /// @notice Aave V3 / Spark callback. Verifies active flash run, lender sender, and self-initiator.
    function executeOperation(
        address asset,
        uint256 amount,
        uint256 premium,
        address initiator,
        bytes calldata params
    ) external returns (bool) {
        if (!inFlash || msg.sender != activeLender) revert InvalidLender();
        if (initiator != address(this)) revert InvalidInitiator();

        (, , Step[] memory steps) = abi.decode(params, (address, uint256, Step[]));
        _executeSteps(steps);
        _resetAndApprove(asset, msg.sender, amount + premium);
        return true;
    }

    /// @notice Balancer V2 Vault callback.
    function receiveFlashLoan(
        address[] calldata tokens,
        uint256[] calldata amounts,
        uint256[] calldata feeAmounts,
        bytes calldata userData
    ) external {
        if (!inFlash || msg.sender != activeLender) revert InvalidLender();

        (, , Step[] memory steps) = abi.decode(userData, (address, uint256, Step[]));
        _executeSteps(steps);
        for (uint256 i = 0; i < tokens.length; i++) {
            _safeTransfer(tokens[i], msg.sender, amounts[i] + feeAmounts[i]);
        }
    }

    /// @notice Morpho Blue callback.
    function onMorphoFlashLoan(uint256 assets, bytes calldata data) external {
        if (!inFlash || msg.sender != activeLender) revert InvalidLender();

        (address asset, , Step[] memory steps) = abi.decode(data, (address, uint256, Step[]));
        _executeSteps(steps);
        _resetAndApprove(asset, msg.sender, assets);
    }

    /// @notice Uniswap v4 PoolManager unlock callback (Robinhood Chain 4663 & v4 chains).
    function unlockCallback(bytes calldata data) external returns (bytes memory) {
        if (!inFlash || msg.sender != activeLender) revert InvalidLender();

        (address asset, uint256 amount, Step[] memory steps) = abi.decode(data, (address, uint256, Step[]));
        IUniV4PoolManager pm = IUniV4PoolManager(msg.sender);
        pm.take(asset, address(this), amount);
        _executeSteps(steps);
        pm.sync(asset);
        _safeTransfer(asset, msg.sender, amount);
        pm.settle();
        return "";
    }

    /// @notice Sweeps an entire ERC-20 balance to `to` (owner only).
    function sweep(address token, address to) external onlyOwner {
        uint256 bal = IERC20(token).balanceOf(address(this));
        if (bal > 0) _safeTransfer(token, to, bal);
    }

    /// @notice Withdraws native ETH to `to` (owner only).
    function withdraw(address payable to, uint256 amount) external onlyOwner {
        if (to == address(0)) revert TransferFailed();
        (bool ok, ) = to.call{value: amount}("");
        if (!ok) revert TransferFailed();
    }

    function _executeSteps(Step[] memory steps) internal {
        for (uint256 i = 0; i < steps.length; i++) {
            Step memory s = steps[i];
            if (!allowedTargets[s.target]) revert TargetNotAllowed(s.target);

            bytes memory data = s.data;
            uint256 amount = s.approveAmount;
            if (s.useFullBalance) {
                if (s.approveToken == address(0)) revert ZeroBalance();
                amount = IERC20(s.approveToken).balanceOf(address(this));
                if (amount == 0) revert ZeroBalance();
                if (s.amountOffset + 32 > data.length) revert InvalidAmountOffset();
                uint256 off = s.amountOffset;
                assembly {
                    mstore(add(add(data, 32), off), amount)
                }
            }

            // B6 (v1.5.0): per-call approvals. Grant exactly the amount this step needs (USDT-safe:
            // reset to 0 first when a non-zero allowance is already present), then reset the
            // allowance to 0 right after the router call so no permanent approval is left behind.
            bool needApprove = s.approveToken != address(0) && s.approveSpender != address(0) && amount > 0;
            if (needApprove) {
                uint256 current = IERC20(s.approveToken).allowance(address(this), s.approveSpender);
                if (current < amount) {
                    if (current > 0) {
                        _safeApprove(s.approveToken, s.approveSpender, 0);
                    }
                    _safeApprove(s.approveToken, s.approveSpender, amount);
                }
            }

            (bool ok, bytes memory reason) = s.target.call(data);
            if (!ok) revert StepFailed(i, reason);

            if (needApprove) {
                uint256 left = IERC20(s.approveToken).allowance(address(this), s.approveSpender);
                if (left > 0) {
                    _safeApprove(s.approveToken, s.approveSpender, 0);
                }
            }
        }
    }

    function _resetAndApprove(address token, address spender, uint256 amount) internal {
        _safeApprove(token, spender, 0);
        if (amount > 0) {
            _safeApprove(token, spender, amount);
        }
    }

    function _safeTransfer(address token, address to, uint256 amount) internal {
        (bool ok, bytes memory data) = token.call(abi.encodeWithSelector(IERC20.transfer.selector, to, amount));
        if (!ok || (data.length > 0 && !abi.decode(data, (bool)))) revert TransferFailed();
    }

    function _safeApprove(address token, address spender, uint256 amount) internal {
        // Force-approve pattern (SafeERC20.forceApprove): USDT-style tokens revert when the
        // current allowance is non-zero and the new amount is non-zero, so reset to 0 first.
        uint256 current = IERC20(token).allowance(address(this), spender);
        if (current != 0 && amount != 0 && current != amount) {
            (bool ok0, bytes memory data0) = token.call(abi.encodeWithSelector(IERC20.approve.selector, spender, 0));
            if (!ok0 || (data0.length > 0 && !abi.decode(data0, (bool)))) revert TransferFailed();
        }
        (bool ok, bytes memory data) = token.call(abi.encodeWithSelector(IERC20.approve.selector, spender, amount));
        if (!ok || (data.length > 0 && !abi.decode(data, (bool)))) revert TransferFailed();
    }

    receive() external payable {}
}
